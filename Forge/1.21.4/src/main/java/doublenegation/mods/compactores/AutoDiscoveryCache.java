package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Simple JSON-based persistent cache for auto-discovered modded ore block IDs.
 * <p>
 * This solves the fundamental Forge limitation: we can't know about all modded ores
 * during registration (other mods may not have registered yet), and tags aren't
 * available until world load. So we scan AFTER registration (in commonSetup) and
 * cache results for the NEXT game launch when DeferredRegister can use them.
 * <p>
 * File: config/compactores/_auto_discovered.json
 */
public class AutoDiscoveryCache {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<OreEntry>>() {}.getType();

    /**
     * A single discovered ore entry.
     * Uses public fields for Gson serialization (records may not work with all Gson versions).
     */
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

    private static Path getCachePath() {
        return FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_auto_discovered.json");
    }

    /**
     * Load auto-discovered ore entries from the JSON cache file.
     * Returns an empty list if the file doesn't exist or is corrupt.
     */
    public static List<OreEntry> load() {
        Path path = getCachePath();
        if (!Files.exists(path)) {
            LOGGER.debug("No auto-discovery cache found at {}", path);
            return Collections.emptyList();
        }
        try {
            String json = Files.readString(path);
            List<OreEntry> entries = GSON.fromJson(json, LIST_TYPE);
            if (entries != null && !entries.isEmpty()) {
                Set<String> disabled = loadDisabledOres();
                if (!disabled.isEmpty()) {
                    entries.removeIf(e -> disabled.contains(e.blockId));
                }
                LOGGER.info("Compact Ores: Loaded {} auto-discovered ores from cache", entries.size());
                return entries;
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to read auto-discovery cache (will re-scan): {}", e.getMessage());
        }
        return Collections.emptyList();
    }

    /**
     * Save auto-discovered ore entries to the JSON cache file.
     * Overwrites any previous cache.
     */
    public static void save(List<OreEntry> entries) {
        Path path = getCachePath();
        try {
            Files.createDirectories(path.getParent());
            String json = GSON.toJson(entries, LIST_TYPE);
            Files.writeString(path, json);
            LOGGER.info("Compact Ores: Saved {} auto-discovered ores to cache", entries.size());
        } catch (IOException e) {
            LOGGER.error("Failed to write auto-discovery cache", e);
        }
    }


    // ── Explicitly disabled ores ───────────────────────────────────────
    // Written by the Ore Configuration screen. Auto-discovery must never
    // resurrect these blocks after a restart.
    private static Path getDisabledPath() {
        return FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("disabled_ores.txt");
    }

    public static Set<String> loadDisabledOres() {
        Path path = getDisabledPath();
        if (!Files.exists(path)) return new HashSet<>();
        try {
            Set<String> result = new HashSet<>();
            for (String line : Files.readAllLines(path)) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) result.add(line);
            }
            if (!result.isEmpty()) LOGGER.info("Loaded {} disabled ore IDs", result.size());
            return result;
        } catch (Exception e) {
            LOGGER.warn("Failed to read disabled_ores.txt: {}", e.getMessage());
            return new HashSet<>();
        }
    }

    public static void saveDisabledOres(Set<String> ids) {
        Path path = getDisabledPath();
        try {
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# Compact Ores Port - disabled ore IDs");
            lines.add("# These blocks are never auto-discovered or registered");
            ids.stream().sorted().forEach(lines::add);
            Files.write(path, lines);
            LOGGER.info("Saved {} disabled ore IDs", ids.size());
        } catch (IOException e) {
            LOGGER.error("Failed to write disabled_ores.txt", e);
        }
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

    // ═════════════════════════════════════════════════════════════════
    //  MOD FINGERPRINT — detect new/updated mods at game start
    // ═════════════════════════════════════════════════════════════════

    private static final Type MAP_TYPE = new TypeToken<Map<String, String>>() {}.getType();

    private static Path getFingerprintPath() {
        return FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("_mod_fingerprint.json");
    }

    /**
     * Build a fingerprint of all currently loaded mods: {modId → version}.
     * Excludes minecraft, forge, and our own mod.
     */
    public static Map<String, String> buildCurrentFingerprint() {
        Map<String, String> fp = new TreeMap<>();
        for (var modInfo : ModList.get().getMods()) {
            String id = modInfo.getModId();
            if ("minecraft".equals(id) || "forge".equals(id) || CompactOres.MOD_ID.equals(id)) continue;
            fp.put(id, modInfo.getVersion().toString());
        }
        return fp;
    }

    /**
     * Load saved mod fingerprint from disk.
     * Returns empty map if file doesn't exist.
     */
    public static Map<String, String> loadModFingerprint() {
        Path path = getFingerprintPath();
        if (!Files.exists(path)) return Collections.emptyMap();
        try {
            String json = Files.readString(path);
            Map<String, String> fp = GSON.fromJson(json, MAP_TYPE);
            return fp != null ? fp : Collections.emptyMap();
        } catch (Exception e) {
            LOGGER.warn("Failed to read mod fingerprint: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * Save current mod fingerprint to disk.
     */
    public static void saveModFingerprint(Map<String, String> fingerprint) {
        Path path = getFingerprintPath();
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(fingerprint, MAP_TYPE));
            LOGGER.info("Compact Ores: Saved mod fingerprint ({} mods)", fingerprint.size());
        } catch (IOException e) {
            LOGGER.error("Failed to write mod fingerprint", e);
        }
    }

    /**
     * Compare current mod list with saved fingerprint.
     * Returns a result describing what changed.
     */
    public static ModChangeResult checkModsChanged() {
        Map<String, String> saved = loadModFingerprint();
        Map<String, String> current = buildCurrentFingerprint();

        if (saved.isEmpty()) {
            // First run — no previous fingerprint
            return new ModChangeResult(true, current.size(), 0, 0, "first_run");
        }

        List<String> added = new ArrayList<>();
        List<String> updated = new ArrayList<>();
        List<String> removed = new ArrayList<>();

        for (var entry : current.entrySet()) {
            String savedVer = saved.get(entry.getKey());
            if (savedVer == null) {
                added.add(entry.getKey());
            } else if (!savedVer.equals(entry.getValue())) {
                updated.add(entry.getKey());
            }
        }
        for (String id : saved.keySet()) {
            if (!current.containsKey(id)) {
                removed.add(id);
            }
        }

        boolean changed = !added.isEmpty() || !updated.isEmpty() || !removed.isEmpty();
        String reason = changed
                ? String.format("+%d new, ~%d updated, -%d removed", added.size(), updated.size(), removed.size())
                : "no_changes";

        ModChangeResult result = new ModChangeResult(changed, added.size(), updated.size(), removed.size(), reason);
        if (changed) {
            LOGGER.info("Compact Ores: Mod list changed! {}", reason);
            for (String id : added)   LOGGER.info("  NEW MOD: {} ({})", id, current.get(id));
            for (String id : updated) LOGGER.info("  UPDATED: {} ({} → {})", id, saved.get(id), current.get(id));
            for (String id : removed) LOGGER.info("  REMOVED: {}", id);
        }
        return result;
    }

    /** Result of mod fingerprint comparison */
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
