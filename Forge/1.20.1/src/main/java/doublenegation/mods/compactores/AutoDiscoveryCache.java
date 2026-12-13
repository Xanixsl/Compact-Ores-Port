package doublenegation.mods.compactores;

import com.google.gson.reflect.TypeToken;
import doublenegation.mods.compactores.cachedb.CacheJson;
import doublenegation.mods.compactores.cachedb.DbModel;
import doublenegation.mods.compactores.cachedb.ModChangeSet;
import doublenegation.mods.compactores.cachedb.OreDatabase;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Type;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Compatibility facade over {@link OreDatabase}.
 * <p>
 * Historically this class owned {@code _auto_discovered.json} and a mod
 * fingerprint file. Those responsibilities now live in the incremental,
 * versioned database under {@code config/compactores/db} so there is a single
 * cache system. The public API is preserved because the rest of the mod (and
 * the resource-pack pipeline) depends on it.
 * <p>
 * The disabled-ore list ({@code _disabled.json}) is user configuration, not
 * cache, so it stays a separate atomically-written file and is never pruned
 * when a mod disappears.
 */
public class AutoDiscoveryCache {

    private static final Logger LOGGER = LogManager.getLogger();

    /** A single discovered ore entry. Public fields for Gson compatibility. */
    public static class OreEntry {
        public String blockId;      // e.g. "mekanism:tin_ore"
        public String oreTexture;   // e.g. "mekanism:block/tin_ore"
        public String rockTexture;  // e.g. "minecraft:block/stone"

        public OreEntry() {} // Gson deserialization

        public OreEntry(String blockId, String oreTexture, String rockTexture) {
            this.blockId = blockId;
            this.oreTexture = oreTexture;
            this.rockTexture = rockTexture;
        }
    }

    // ── Auto-discovered ores (backed by the database) ──────────────────

    /**
     * Load all active (present) auto-discovered ore entries from the database.
     * Entries from removed mods are kept on disk but not returned.
     */
    public static List<OreEntry> load() {
        OreDatabase db = OreDatabase.get();
        List<DbModel.OreRecord> records = db.getActiveOres();
        List<OreEntry> entries = new ArrayList<>(records.size());
        for (DbModel.OreRecord record : records) {
            entries.add(new OreEntry(record.blockId, record.oreTexture, record.rockTexture));
        }
        LOGGER.info("Auto-discovery database: {} active ores ({} total, {} absent)",
                entries.size(), db.getTotalOreCount(), db.getAbsentOreCount());
        return entries;
    }

    /**
     * Replace the active ore snapshot. Kept for API compatibility; the normal
     * startup path updates the database directly.
     */
    public static void save(List<OreEntry> entries) {
        long now = System.currentTimeMillis();
        List<DbModel.OreRecord> records = new ArrayList<>();
        if (entries != null) {
            for (OreEntry entry : entries) {
                if (entry == null || entry.blockId == null) continue;
                DbModel.OreRecord record = new DbModel.OreRecord();
                record.blockId = entry.blockId;
                record.modId = OreDatabase.namespaceOf(entry.blockId);
                record.oreTexture = entry.oreTexture;
                record.rockTexture = entry.rockTexture;
                record.source = "legacy_save";
                record.present = true;
                record.lastSeen = now;
                records.add(record);
            }
        }
        OreDatabase db = OreDatabase.get();
        db.replaceActiveOres(records);
        if (!db.save()) LOGGER.error("Auto-discovery database save FAILED");
        else LOGGER.info("Auto-discovery database: saved {} active ores", records.size());
    }

    // ── Disabled-ore user settings ─────────────────────────────────────

    private static final Type STRING_SET_TYPE = new TypeToken<Set<String>>() {}.getType();

    private static Path getDisabledPath() {
        return FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_disabled.json");
    }

    /**
     * Load the explicit disabled-ore list written by the in-game Ore Config
     * screen. Auto-discovery must not resurrect these blocks on the next
     * launch; otherwise a disabled ore reappears after every restart.
     */
    public static Set<String> loadDisabled() {
        Set<String> ids = CacheJson.read(getDisabledPath(), STRING_SET_TYPE,
                () -> new LinkedHashSet<String>());
        return ids != null ? new LinkedHashSet<>(ids) : new LinkedHashSet<>();
    }

    public static boolean saveDisabled(Set<String> ids) {
        boolean ok = CacheJson.write(getDisabledPath(), ids);
        if (ok) LOGGER.info("Saved {} disabled ores", ids.size());
        else LOGGER.error("Failed to save {} disabled ores", ids.size());
        return ok;
    }

    /**
     * Convert an OreEntry to a CompactOre with sensible defaults.
     * Used during mod construction when the discovered ores don't have TOML configs.
     */
    public static CompactOre toCompactOre(OreEntry entry) {
        String resourceName = "compactore__" + entry.blockId.replace(":", "__");
        return new CompactOre(
                entry.blockId,
                resourceName,
                3, 5,       // minRolls, maxRolls
                0.1f,       // spawnProbability
                entry.oreTexture,
                entry.rockTexture,
                true,       // generateTexture
                -3,         // maxOreLayerColorDiff (shading-aware)
                true,       // retrogen
                true,       // useGetDrops (safest for unknown ores)
                false       // lateGeneration
        );
    }

    // ── Mod fingerprint (backed by the database) ───────────────────────

    /**
     * Build a fingerprint of all currently loaded mods: {modId -> version}.
     * Excludes minecraft, forge, and our own mod.
     */
    public static Map<String, String> buildCurrentFingerprint() {
        Map<String, String> fingerprint = new TreeMap<>();
        for (var modInfo : ModList.get().getMods()) {
            String id = modInfo.getModId();
            if ("minecraft".equals(id) || "forge".equals(id) || CompactOres.MOD_ID.equals(id)) continue;
            fingerprint.put(id, modInfo.getVersion().toString());
        }
        return fingerprint;
    }

    /** Saved mod -> version map from the database startup snapshot. */
    public static Map<String, String> loadModFingerprint() {
        return OreDatabase.get().getSavedModVersions();
    }

    /** Update saved mod versions (API compatibility). */
    public static void saveModFingerprint(Map<String, String> fingerprint) {
        OreDatabase db = OreDatabase.get();
        db.applyModVersions(fingerprint);
        if (!db.save()) LOGGER.error("Mod fingerprint save FAILED");
    }

    /**
     * Compare current mod list with saved database.
     */
    public static ModChangeResult checkModsChanged() {
        ModChangeSet changes = OreDatabase.get().detectModChanges();
        return new ModChangeResult(changes.changed(), changes.addedCount(),
                changes.updatedCount(), changes.removedCount(), changes.describe());
    }

    /** Result of mod fingerprint comparison. */
    public static class ModChangeResult {
        public final boolean changed;
        public final int addedCount;
        public final int updatedCount;
        public final int removedCount;
        public final String reason;

        public ModChangeResult(boolean changed, int addedCount, int updatedCount, int removedCount, String reason) {
            this.changed = changed;
            this.addedCount = addedCount;
            this.updatedCount = updatedCount;
            this.removedCount = removedCount;
            this.reason = reason;
        }
    }
}
