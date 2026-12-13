package doublenegation.mods.compactores.cachedb;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import doublenegation.mods.compactores.CompactOres;
import doublenegation.mods.compactores.ModdedOreScanner;
import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Incremental, versioned database of installed mods, ore blocks and items.
 * <p>
 * On disk (config/compactores/db):
 * <ul>
 *   <li>{@code mods.json}      - one record per known mod (id, version, JAR name/size/mtime/content hash, presence)</li>
 *   <li>{@code ores.json}      - one record per known ore block (id, textures, harvest data, presence)</li>
 *   <li>{@code items.json}     - one record per known ore item</li>
 *   <li>{@code startup_cache.json} - compact snapshot + per-stage timings for the last run</li>
 * </ul>
 * Only mods whose id is new, whose version changed, or whose JAR content
 * fingerprint changed are ever re-read. Unchanged mods reuse their cached
 * entries. Removed mods keep their data but are marked {@code present=false} so
 * user configuration is never destroyed and a returning mod is picked up again.
 * <p>
 * All file IO is atomic and corrupt files are quarantined instead of crashing
 * startup. This class is the single source of truth for auto-discovery data;
 * {@code AutoDiscoveryCache} is a thin compatibility facade over it.
 */
public final class OreDatabase {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final int SCHEMA_VERSION = 2;

    private static final Set<String> IGNORED_MODS =
            new HashSet<>(Arrays.asList("minecraft", "forge", CompactOres.MOD_ID));

    private static final Type LEGACY_ORE_LIST = new TypeToken<List<LegacyOre>>() {}.getType();
    private static final Type STRING_MAP = new TypeToken<Map<String, String>>() {}.getType();

    private static OreDatabase INSTANCE;

    /** Minimal shape of the pre-database legacy cache file. */
    private static final class LegacyOre {
        String blockId;
        String oreTexture;
        String rockTexture;
    }

    /** Live mod metadata collected from ModList (not serialized). */
    private static final class LiveMod {
        String modId;
        String version;
        String jarName;
        Path jarPath;
        long size = -1L;
        long modified = -1L;
        String contentHash;
        boolean hashComputed;
    }

    private final Path dbRoot;
    private final Path modsPath;
    private final Path oresPath;
    private final Path itemsPath;
    private final Path startupPath;

    private final DbModel.ModsFile mods = new DbModel.ModsFile();
    private final DbModel.OresFile ores = new DbModel.OresFile();
    private final DbModel.ItemsFile items = new DbModel.ItemsFile();
    private DbModel.StartupCache startup = new DbModel.StartupCache();

    private final Map<String, Long> timings = new TreeMap<>();
    private ModChangeSet pending;
    private boolean dirty;

    private OreDatabase(Path dbRoot) {
        this.dbRoot = dbRoot;
        this.modsPath = dbRoot.resolve("mods.json");
        this.oresPath = dbRoot.resolve("ores.json");
        this.itemsPath = dbRoot.resolve("items.json");
        this.startupPath = dbRoot.resolve("startup_cache.json");
    }

    /** Lazily open the shared database at config/compactores/db. */
    public static synchronized OreDatabase get() {
        if (INSTANCE == null) {
            OreDatabase db = new OreDatabase(FMLPaths.CONFIGDIR.get().resolve("compactores").resolve("db"));
            db.load();
            INSTANCE = db;
        }
        return INSTANCE;
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Load / migrate
    // ═══════════════════════════════════════════════════════════════════

    private void load() {
        long start = System.nanoTime();
        try {
            Files.createDirectories(dbRoot);
        } catch (IOException e) {
            LOGGER.warn("Ore database: could not create {}: {}", dbRoot, e.toString());
        }

        DbModel.ModsFile modsFile = CacheJson.read(modsPath, DbModel.ModsFile.class, DbModel.ModsFile::new);
        DbModel.OresFile oresFile = CacheJson.read(oresPath, DbModel.OresFile.class, DbModel.OresFile::new);
        DbModel.ItemsFile itemsFile = CacheJson.read(itemsPath, DbModel.ItemsFile.class, DbModel.ItemsFile::new);
        DbModel.StartupCache startupFile = CacheJson.read(startupPath, DbModel.StartupCache.class, DbModel.StartupCache::new);

        this.mods.mods = modsFile.mods != null ? new TreeMap<>(modsFile.mods) : new TreeMap<>();
        this.ores.ores = oresFile.ores != null ? new TreeMap<>(oresFile.ores) : new TreeMap<>();
        this.items.items = itemsFile.items != null ? new TreeMap<>(itemsFile.items) : new TreeMap<>();
        this.startup = startupFile != null ? startupFile : new DbModel.StartupCache();

        int loadedSchema = Math.max(Math.max(modsFile.schemaVersion, oresFile.schemaVersion),
                Math.max(itemsFile.schemaVersion, startup.schemaVersion));
        migrate(loadedSchema);
        normalize();
        importLegacyIfEmpty();
        reconstructModsFromStartupIfNeeded();

        timings.put("load", ms(System.nanoTime() - start));
        LOGGER.info("Ore database loaded: {} mods, {} ores ({} active / {} absent), {} items [schema {}] in {} ms",
                mods.mods.size(), ores.ores.size(), countActiveOres(), countAbsentOres(),
                items.items.size(), SCHEMA_VERSION, timings.get("load"));
        if (startup.modCount > 0) {
            LOGGER.info("Ore database previous startup snapshot: {} mods, {} ores, {} items (MC {}, Forge {})",
                    startup.modCount, startup.oreCount, startup.itemCount,
                    startup.minecraftVersion, startup.forgeVersion);
        }
    }

    private void migrate(int from) {
        if (from > 0 && from < SCHEMA_VERSION) {
            LOGGER.info("Ore database: migrating schema {} -> {}", from, SCHEMA_VERSION);
            if (from < 2) {
                // v1 had no explicit presence/source fields. Treat existing rows as
                // present legacy data and require one registry refresh.
                for (DbModel.ModRecord r : mods.mods.values()) {
                    if (r.lastScanReason == null) r.lastScanReason = "migrated";
                    r.needsRegistryScan = true;
                }
                for (DbModel.OreRecord r : ores.ores.values()) {
                    if (r.source == null) r.source = "legacy";
                    r.present = true;
                }
                for (DbModel.ItemRecord r : items.items.values()) {
                    r.present = true;
                }
            }
        } else if (from > SCHEMA_VERSION) {
            LOGGER.warn("Ore database schema {} is newer than this build ({}) - reading best-effort",
                    from, SCHEMA_VERSION);
        }
        mods.schemaVersion = SCHEMA_VERSION;
        ores.schemaVersion = SCHEMA_VERSION;
        items.schemaVersion = SCHEMA_VERSION;
        startup.schemaVersion = SCHEMA_VERSION;
    }

    private void normalize() {
        Map<String, DbModel.OreRecord> fixedOres = new TreeMap<>();
        for (Map.Entry<String, DbModel.OreRecord> e : ores.ores.entrySet()) {
            DbModel.OreRecord r = e.getValue();
            if (r == null) continue;
            String key = r.blockId != null ? r.blockId : e.getKey();
            if (key == null) continue;
            if (r.blockId == null) r.blockId = key;
            if (r.modId == null || r.modId.isEmpty()) r.modId = namespaceOf(key);
            fixedOres.put(key, r);
        }
        ores.ores = fixedOres;

        Map<String, DbModel.ItemRecord> fixedItems = new TreeMap<>();
        for (Map.Entry<String, DbModel.ItemRecord> e : items.items.entrySet()) {
            DbModel.ItemRecord r = e.getValue();
            if (r == null) continue;
            String key = r.itemId != null ? r.itemId : e.getKey();
            if (key == null) continue;
            if (r.itemId == null) r.itemId = key;
            if (r.modId == null || r.modId.isEmpty()) r.modId = namespaceOf(key);
            fixedItems.put(key, r);
        }
        items.items = fixedItems;

        for (Map.Entry<String, DbModel.ModRecord> e : mods.mods.entrySet()) {
            if (e.getValue() != null && e.getValue().modId == null) e.getValue().modId = e.getKey();
        }
    }

    /**
     * Import the old {@code _auto_discovered.json} / {@code _mod_fingerprint.json}
     * files the first time the new database is empty.
     */
    private void importLegacyIfEmpty() {
        if (!mods.mods.isEmpty() || !ores.ores.isEmpty()) return;
        Path legacyDir = FMLPaths.CONFIGDIR.get().resolve("compactores");
        Path legacyOresPath = legacyDir.resolve("_auto_discovered.json");
        Path legacyFingerprintPath = legacyDir.resolve("_mod_fingerprint.json");

        long now = System.currentTimeMillis();
        boolean imported = false;

        if (Files.exists(legacyOresPath)) {
            List<LegacyOre> list = CacheJson.read(legacyOresPath, LEGACY_ORE_LIST,
                    () -> new ArrayList<LegacyOre>());
            for (LegacyOre legacy : list) {
                if (legacy == null || legacy.blockId == null) continue;
                String modId = namespaceOf(legacy.blockId);
                if (!IGNORED_MODS.contains(modId) && !mods.mods.containsKey(modId)) {
                    DbModel.ModRecord placeholder = new DbModel.ModRecord();
                    placeholder.modId = modId;
                    placeholder.version = "unknown";
                    placeholder.present = false;
                    placeholder.needsRegistryScan = true;
                    placeholder.firstSeen = now;
                    placeholder.lastScanReason = "legacy_import";
                    mods.mods.put(modId, placeholder);
                }
                DbModel.OreRecord r = new DbModel.OreRecord();
                r.blockId = legacy.blockId;
                r.modId = modId;
                r.oreTexture = legacy.oreTexture;
                r.rockTexture = legacy.rockTexture;
                r.source = "legacy";
                r.present = true;
                r.lastSeen = now;
                ores.ores.put(r.blockId, r);
                imported = true;
            }
        }

        if (Files.exists(legacyFingerprintPath)) {
            Map<String, String> fingerprint = CacheJson.read(legacyFingerprintPath, STRING_MAP,
                    () -> new TreeMap<String, String>());
            for (Map.Entry<String, String> e : fingerprint.entrySet()) {
                if (IGNORED_MODS.contains(e.getKey())) continue;
                DbModel.ModRecord rec = new DbModel.ModRecord();
                rec.modId = e.getKey();
                rec.version = e.getValue();
                rec.present = false;
                rec.needsRegistryScan = true;
                rec.firstSeen = now;
                rec.lastScanReason = "legacy_import";
                mods.mods.put(rec.modId, rec);
                imported = true;
            }
        }

        if (imported) {
            markDirty();
            LOGGER.info("Ore database: migrated legacy cache ({} ores, {} mod fingerprint entries)",
                    ores.ores.size(), mods.mods.size());
        }
    }

    /**
     * If mods.json was lost/corrupt but startup_cache.json survived, rebuild mod
     * records from it so unchanged mods can still reuse their cached ore data
     * instead of forcing a full rescan.
     */
    private void reconstructModsFromStartupIfNeeded() {
        if (!mods.mods.isEmpty()) return;
        if (startup == null || startup.modVersions == null || startup.modVersions.isEmpty()) return;

        for (Map.Entry<String, String> e : startup.modVersions.entrySet()) {
            if (e.getKey() == null) continue;
            DbModel.ModRecord rec = new DbModel.ModRecord();
            rec.modId = e.getKey();
            rec.version = e.getValue();
            rec.present = false;
            rec.needsRegistryScan = true;
            rec.firstSeen = startup.generatedAt;
            rec.lastScanReason = "startup_cache_rebuild";
            if (startup.modFingerprints != null) {
                rec.contentHash = startup.modFingerprints.get(e.getKey());
            }
            mods.mods.put(rec.modId, rec);
        }
        markDirty();
        LOGGER.info("Ore database: rebuilt {} mod record(s) from startup_cache.json", mods.mods.size());
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Mod change detection (incremental)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Compare the live mod list with the saved database. Safe to call more than
     * once: the computed result is cached for this launch.
     */
    public synchronized ModChangeSet detectModChanges() {
        if (pending != null) return pending;

        long startNs = System.nanoTime();
        ModChangeSet changes = new ModChangeSet();
        changes.firstRun = mods.mods.isEmpty();

        Map<String, LiveMod> live = collectLiveMods();
        long now = System.currentTimeMillis();

        for (LiveMod lm : live.values()) {
            changes.versions.put(lm.modId, lm.version);
            changes.jarPaths.put(lm.modId, lm.jarPath);

            DbModel.ModRecord rec = mods.mods.get(lm.modId);
            if (rec == null) {
                rec = new DbModel.ModRecord();
                rec.modId = lm.modId;
                rec.firstSeen = now;
                rec.present = true;
                rec.version = lm.version;
                applyJarMeta(rec, lm);
                rec.lastSeen = now;
                rec.lastScanReason = "added";
                rec.needsRegistryScan = true;
                mods.mods.put(lm.modId, rec);
                changes.added.add(lm.modId);
                changes.reasons.put(lm.modId, "new mod");
                continue;
            }

            boolean wasAbsent = !rec.present;
            String oldVersion = rec.version;
            rec.present = true;
            rec.lastSeen = now;

            if (wasAbsent) {
                boolean sameVersion = Objects.equals(oldVersion, lm.version);
                String hash = null;
                boolean contentSame = false;
                if (sameVersion && rec.contentHash != null) {
                    hash = contentHash(lm);
                    contentSame = rec.contentHash.equals(hash);
                }
                applyJarMeta(rec, lm);
                if (hash != null) rec.contentHash = hash;
                if (sameVersion && contentSame) {
                    reactivateIds(rec.activeOreIds, rec.activeItemIds);
                    changes.unchanged.add(lm.modId);
                    changes.reasons.put(lm.modId, "returned, reused cached data");
                } else {
                    rec.version = lm.version;
                    rec.contentHash = null;
                    rec.needsRegistryScan = true;
                    rec.lastScanReason = "returned_changed";
                    changes.updated.add(lm.modId);
                    changes.reasons.put(lm.modId, "returned with changes");
                }
                continue;
            }

            if (!Objects.equals(oldVersion, lm.version)) {
                applyJarMeta(rec, lm);
                rec.version = lm.version;
                rec.contentHash = null;
                rec.needsRegistryScan = true;
                rec.lastScanReason = "version_changed";
                changes.updated.add(lm.modId);
                changes.reasons.put(lm.modId, "version " + safe(oldVersion) + " -> " + safe(lm.version));
                continue;
            }

            boolean metaSame = rec.jarSize == lm.size
                    && rec.jarModified == lm.modified
                    && Objects.equals(rec.jarName, lm.jarName);

            if (metaSame && !rec.needsRegistryScan && (rec.contentHash != null || lm.jarPath == null)) {
                changes.unchanged.add(lm.modId);
                continue;
            }

            String hash = contentHash(lm);
            if (hash == null && lm.jarPath == null && !rec.needsRegistryScan) {
                // No readable JAR and version/metadata unchanged: trust the cache.
                applyJarMeta(rec, lm);
                changes.unchanged.add(lm.modId);
                continue;
            }
            boolean contentSame = rec.contentHash != null && rec.contentHash.equals(hash);
            applyJarMeta(rec, lm);
            rec.contentHash = hash;
            if (contentSame && !rec.needsRegistryScan) {
                changes.unchanged.add(lm.modId);
            } else {
                rec.needsRegistryScan = true;
                rec.lastScanReason = contentSame ? "pending_registry_scan" : "content_changed";
                changes.updated.add(lm.modId);
                changes.reasons.put(lm.modId,
                        contentSame ? "pending registry scan" : "JAR content changed");
            }
        }

        // Anything in the database but not loaded was removed.
        for (DbModel.ModRecord rec : mods.mods.values()) {
            if (live.containsKey(rec.modId)) continue;
            if (rec.present) {
                rec.present = false;
                rec.lastScanReason = "removed";
                // Remember exactly what was active, then mark only those rows
                // absent. Data is kept for when the mod returns; stale rows that
                // were already inactive must not be resurrected.
                if (rec.activeOreIds == null || rec.activeOreIds.isEmpty()) {
                    rec.activeOreIds = collectActiveOreIds(rec.modId);
                }
                if (rec.activeItemIds == null || rec.activeItemIds.isEmpty()) {
                    rec.activeItemIds = collectActiveItemIds(rec.modId);
                }
                deactivateIds(rec.activeOreIds, rec.activeItemIds);
                changes.removed.add(rec.modId);
                changes.reasons.put(rec.modId, "removed (data preserved)");
            }
        }

        changes.detectMs = ms(System.nanoTime() - startNs);
        timings.put("detect", changes.detectMs);
        pending = changes;
        logChangeSummary(changes);
        return changes;
    }

    private void logChangeSummary(ModChangeSet changes) {
        LOGGER.info("Mod scan: {} mods found ({} cache hits, {} new, {} updated, {} removed){} in {} ms",
                changes.versions.size(), changes.unchanged.size(), changes.added.size(),
                changes.updated.size(), changes.removed.size(),
                changes.firstRun ? " [first run: building database]" : "", changes.detectMs);
        for (String id : changes.added) {
            LOGGER.info("  NEW MOD: {} ({})", id, changes.versions.get(id));
        }
        for (String id : changes.updated) {
            LOGGER.info("  UPDATED: {} - {}", id, changes.reasons.get(id));
        }
        for (String id : changes.removed) {
            LOGGER.info("  REMOVED: {} - cached data kept, user config untouched", id);
        }
    }

    private Map<String, LiveMod> collectLiveMods() {
        Map<String, LiveMod> result = new TreeMap<>();
        for (var modInfo : ModList.get().getMods()) {
            String modId = modInfo.getModId();
            if (IGNORED_MODS.contains(modId)) continue;
            if (result.containsKey(modId)) continue;

            LiveMod lm = new LiveMod();
            lm.modId = modId;
            try {
                lm.version = modInfo.getVersion().toString();
            } catch (Throwable t) {
                lm.version = "unknown";
            }

            Path jarPath = null;
            String jarName = null;
            try {
                var owning = modInfo.getOwningFile();
                if (owning != null) {
                    var modFile = owning.getFile();
                    if (modFile != null) {
                        jarPath = modFile.getFilePath();
                        jarName = modFile.getFileName();
                    }
                }
            } catch (Throwable ignored) {
                // fall back to scanning the mods directory below
            }
            if (jarPath == null) {
                jarPath = resolveJarInModsDir(modId);
            }
            if (jarName == null && jarPath != null) {
                jarName = jarPath.getFileName().toString();
            }
            lm.jarPath = jarPath;
            lm.jarName = jarName;
            try {
                if (jarPath != null && Files.isRegularFile(jarPath)) {
                    lm.size = Files.size(jarPath);
                    lm.modified = Files.getLastModifiedTime(jarPath).toMillis();
                }
            } catch (IOException ignored) {
                // leave size/modified at -1 so the mod is treated as changed
            }
            result.put(modId, lm);
        }
        return result;
    }

    private String contentHash(LiveMod lm) {
        if (!lm.hashComputed) {
            lm.hashComputed = true;
            lm.contentHash = JarFingerprint.of(lm.jarPath, lm.modId);
        }
        return lm.contentHash;
    }

    private void applyJarMeta(DbModel.ModRecord rec, LiveMod lm) {
        rec.jarName = lm.jarName;
        rec.jarPath = lm.jarPath != null ? lm.jarPath.toString() : null;
        rec.jarSize = lm.size;
        rec.jarModified = lm.modified;
    }

    private void applyJarMeta(DbModel.ModRecord rec, Path jar) {
        rec.jarName = jar.getFileName().toString();
        rec.jarPath = jar.toString();
        try {
            rec.jarSize = Files.size(jar);
            rec.jarModified = Files.getLastModifiedTime(jar).toMillis();
        } catch (IOException ignored) {
            rec.jarSize = -1L;
            rec.jarModified = -1L;
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  JAR scanning (changed mods only)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Scan only the JARs of new/updated mods and refresh their ore records.
     *
     * @return the ore records discovered by the JAR scan this run
     */
    public synchronized List<DbModel.OreRecord> scanChangedJars() {
        ModChangeSet changes = detectModChanges();
        List<DbModel.OreRecord> found = new ArrayList<>();

        Set<String> toScan = new TreeSet<>();
        toScan.addAll(changes.added);
        toScan.addAll(changes.updated);

        if (toScan.isEmpty()) {
            LOGGER.info("JAR scan: no new/updated mods; skipping all JAR reads ({} mods cached)",
                    changes.unchanged.size());
            return found;
        }

        long startNs = System.nanoTime();
        int jarsScanned = 0;
        int jarsFailed = 0;
        int jarsMissing = 0;

        for (String modId : toScan) {
            Path jar = changes.jarPaths.get(modId);
            if (jar == null) jar = resolveJarInModsDir(modId);
            if (jar == null || !Files.isRegularFile(jar)) {
                jarsMissing++;
                LOGGER.info("JAR scan: no JAR found for {}; keeping cached entries", modId);
                continue;
            }

            try {
                List<DbModel.OreRecord> modOres = scanJarForOres(jar, modId);
                beginModDataRefresh(modId);
                for (DbModel.OreRecord record : modOres) {
                    record.present = true;
                    if (record.modId == null) record.modId = modId;
                    ores.ores.put(record.blockId, record);
                    found.add(record);
                }
                DbModel.ModRecord rec = mods.mods.get(modId);
                if (rec != null) {
                    applyJarMeta(rec, jar);
                    rec.contentHash = JarFingerprint.of(jar, modId);
                    rec.needsRegistryScan = true;
                    rec.lastScanReason = changes.reasons.getOrDefault(modId, "jar_scan");
                }
                jarsScanned++;
                LOGGER.info("JAR scan: {} -> {} ore-like blocks from {}",
                        modId, modOres.size(), jar.getFileName());
            } catch (Exception e) {
                jarsFailed++;
                LOGGER.warn("JAR scan: failed to scan {} for {}: {}",
                        jar.getFileName(), modId, e.toString());
            }
        }

        long elapsed = ms(System.nanoTime() - startNs);
        changes.scanMs = elapsed;
        timings.put("jarScan", elapsed);
        LOGGER.info("JAR scan complete in {} ms: {} scanned, {} failed, {} missing; {} ore entries found",
                elapsed, jarsScanned, jarsFailed, jarsMissing, found.size());

        markDirty();
        save();
        return found;
    }

    private List<DbModel.OreRecord> scanJarForOres(Path jar, String modId) throws IOException {
        List<DbModel.OreRecord> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> tagOreIds = new LinkedHashSet<>();
        long now = System.currentTimeMillis();
        String prefix = "assets/" + modId + "/blockstates/";

        try (ZipFile zip = new ZipFile(jar.toFile())) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();

                // Some ores have non-obvious block names (e.g.
                // crystalcraft:deepslate_rhodium_block). Read the datapack
                // forge:ores tag hierarchy so those are not missed.
                if (name.startsWith("data/") && name.contains("/tags/blocks/ores")
                        && name.endsWith(".json")) {
                    readTagOreIds(zip, entry, tagOreIds);
                    continue;
                }

                if (!name.startsWith(prefix) || !name.endsWith(".json")) continue;

                String blockName = name.substring(prefix.length(), name.length() - 5);
                if (blockName.isEmpty() || blockName.indexOf('/') >= 0) continue;
                if (!ModdedOreScanner.isLikelyOreByName(blockName)) continue;

                String fullId = modId + ":" + blockName;
                if (!seen.add(fullId)) continue;
                ResourceLocation resourceLocation = ResourceLocation.tryParse(fullId);
                if (resourceLocation == null) continue;

                DbModel.OreRecord record = new DbModel.OreRecord();
                record.blockId = fullId;
                record.modId = modId;
                record.oreTexture = modId + ":block/" + blockName;
                record.rockTexture = ModdedOreScanner.guessRockTexture(resourceLocation);
                record.source = "jar";
                record.present = true;
                record.lastSeen = now;
                result.add(record);
            }
        }

        for (String fullId : tagOreIds) {
            if (fullId.startsWith("#") || !seen.add(fullId)) continue;
            ResourceLocation resourceLocation = ResourceLocation.tryParse(fullId);
            if (resourceLocation == null || "minecraft".equals(resourceLocation.getNamespace())) continue;
            DbModel.OreRecord record = new DbModel.OreRecord();
            record.blockId = fullId;
            record.modId = resourceLocation.getNamespace();
            record.oreTexture = resourceLocation.getNamespace() + ":block/" + resourceLocation.getPath();
            record.rockTexture = ModdedOreScanner.guessRockTexture(resourceLocation);
            record.source = "tag";
            record.present = true;
            record.lastSeen = now;
            result.add(record);
        }
        return result;
    }

    private static void readTagOreIds(ZipFile zip, ZipEntry entry, Set<String> out) {
        try (var stream = zip.getInputStream(entry)) {
            String text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(text);
            if (root == null || !root.isJsonObject()) return;
            JsonElement values = root.getAsJsonObject().get("values");
            if (values == null || !values.isJsonArray()) return;
            JsonArray array = values.getAsJsonArray();
            for (JsonElement value : array) {
                if (value == null || !value.isJsonPrimitive()) continue;
                String id = value.getAsString();
                if (id != null && id.contains(":")) out.add(id);
            }
        } catch (Exception ignored) {
            // A broken tag file must never abort discovery.
        }
    }

    private Path resolveJarInModsDir(String modId) {
        Path modsDir = FMLPaths.MODSDIR.get();
        if (!Files.isDirectory(modsDir)) return null;

        List<Path> jars = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path p : stream) jars.add(p);
        } catch (IOException e) {
            return null;
        }

        String needle = modId.toLowerCase(Locale.ROOT);
        for (Path jar : jars) {
            if (jar.getFileName().toString().toLowerCase(Locale.ROOT).contains(needle)) return jar;
        }
        String prefix = "assets/" + modId + "/";
        for (Path jar : jars) {
            try (ZipFile zip = new ZipFile(jar.toFile())) {
                Enumeration<? extends ZipEntry> entries = zip.entries();
                while (entries.hasMoreElements()) {
                    if (entries.nextElement().getName().startsWith(prefix)) return jar;
                }
            } catch (Exception ignored) {
                // not a readable JAR: skip
            }
        }
        return null;
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Registry enrichment
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Mods whose block/item data still needs a registry refresh. Empty on a
     * normal warm start once every mod has been scanned at least once.
     */
    public synchronized Set<String> getModsNeedingRegistryScan() {
        Set<String> result = new TreeSet<>();
        for (DbModel.ModRecord rec : mods.mods.values()) {
            if (rec.present && rec.needsRegistryScan) result.add(rec.modId);
        }
        return result;
    }

    /**
     * Apply a registry scan for the given mods. The registry is authoritative
     * for those mods, so their prior ore/item rows are deactivated before the
     * fresh rows are upserted.
     */
    public synchronized void applyRegistryScan(Collection<DbModel.OreRecord> scannedOres,
                                               Collection<DbModel.ItemRecord> scannedItems,
                                               Collection<String> modIds,
                                               long scanMs) {
        Set<String> ids = new HashSet<>(modIds);
        for (String modId : ids) beginModDataRefresh(modId);

        long now = System.currentTimeMillis();
        int oreCount = 0;
        int itemCount = 0;

        if (scannedOres != null) {
            for (DbModel.OreRecord record : scannedOres) {
                if (record == null || record.blockId == null) continue;
                if (record.modId == null) record.modId = namespaceOf(record.blockId);
                if (!ids.contains(record.modId)) continue;
                record.present = true;
                if (record.lastSeen == 0) record.lastSeen = now;
                ores.ores.put(record.blockId, record);
                oreCount++;
            }
        }
        if (scannedItems != null) {
            for (DbModel.ItemRecord record : scannedItems) {
                if (record == null || record.itemId == null) continue;
                if (record.modId == null) record.modId = namespaceOf(record.itemId);
                if (!ids.contains(record.modId)) continue;
                record.present = true;
                if (record.lastSeen == 0) record.lastSeen = now;
                items.items.put(record.itemId, record);
                itemCount++;
            }
        }

        for (String modId : ids) {
            DbModel.ModRecord rec = mods.mods.get(modId);
            if (rec != null) {
                rec.present = true;
                rec.needsRegistryScan = false;
                rec.activeOreIds = collectActiveOreIds(modId);
                rec.activeItemIds = collectActiveItemIds(modId);
                rec.oreCount = rec.activeOreIds.size();
                rec.itemCount = rec.activeItemIds.size();
            }
        }

        timings.put("registryScan", scanMs);
        markDirty();
        LOGGER.info("Registry data applied for {} mod(s): {} ores, {} items ({} ms)",
                ids.size(), oreCount, itemCount, scanMs);
    }

    private void beginModDataRefresh(String modId) {
        for (DbModel.OreRecord rec : ores.ores.values()) {
            if (modId.equals(rec.modId)) rec.present = false;
        }
        for (DbModel.ItemRecord rec : items.items.values()) {
            if (modId.equals(rec.modId)) rec.present = false;
        }
    }

    private List<String> collectActiveOreIds(String modId) {
        List<String> ids = new ArrayList<>();
        for (DbModel.OreRecord rec : ores.ores.values()) {
            if (modId.equals(rec.modId) && rec.present && rec.blockId != null) ids.add(rec.blockId);
        }
        return ids;
    }

    private List<String> collectActiveItemIds(String modId) {
        List<String> ids = new ArrayList<>();
        for (DbModel.ItemRecord rec : items.items.values()) {
            if (modId.equals(rec.modId) && rec.present && rec.itemId != null) ids.add(rec.itemId);
        }
        return ids;
    }

    private void deactivateIds(Collection<String> oreIds, Collection<String> itemIds) {
        if (oreIds != null) {
            for (String id : oreIds) {
                DbModel.OreRecord rec = ores.ores.get(id);
                if (rec != null) rec.present = false;
            }
        }
        if (itemIds != null) {
            for (String id : itemIds) {
                DbModel.ItemRecord rec = items.items.get(id);
                if (rec != null) rec.present = false;
            }
        }
        markDirty();
    }

    private void reactivateIds(Collection<String> oreIds, Collection<String> itemIds) {
        if (oreIds != null) {
            for (String id : oreIds) {
                DbModel.OreRecord rec = ores.ores.get(id);
                if (rec != null) rec.present = true;
            }
        }
        if (itemIds != null) {
            for (String id : itemIds) {
                DbModel.ItemRecord rec = items.items.get(id);
                if (rec != null) rec.present = true;
            }
        }
        markDirty();
    }

    private boolean isModPresent(String modId) {
        DbModel.ModRecord rec = mods.mods.get(modId);
        return rec == null || rec.present;
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Queries / updates
    // ═══════════════════════════════════════════════════════════════════

    public synchronized List<DbModel.OreRecord> getActiveOres() {
        List<DbModel.OreRecord> result = new ArrayList<>();
        for (DbModel.OreRecord record : ores.ores.values()) {
            if (!record.present) continue;
            DbModel.ModRecord mod = mods.mods.get(record.modId);
            if (mod != null && !mod.present) continue;
            // Tag-sourced entries may legitimately not contain "ore" in their
            // path (e.g. crystalcraft:deepslate_rhodium_block). Everything
            // else must still pass the name heuristic; this drops stale
            // machine/fluid false positives from older cache versions.
            String path = record.blockId == null ? "" : namespacePath(record.blockId);
            if (!"tag".equals(record.source) && !ModdedOreScanner.isLikelyOreByName(path)) {
                continue;
            }
            result.add(record);
        }
        result.sort(Comparator.comparing((DbModel.OreRecord r) -> r.blockId == null ? "" : r.blockId));
        return result;
    }

    public synchronized List<DbModel.ItemRecord> getActiveItems() {
        List<DbModel.ItemRecord> result = new ArrayList<>();
        for (DbModel.ItemRecord record : items.items.values()) {
            if (!record.present) continue;
            DbModel.ModRecord mod = mods.mods.get(record.modId);
            if (mod != null && !mod.present) continue;
            result.add(record);
        }
        result.sort(Comparator.comparing((DbModel.ItemRecord r) -> r.itemId == null ? "" : r.itemId));
        return result;
    }

    public synchronized void upsertOre(DbModel.OreRecord record) {
        if (record == null || record.blockId == null) return;
        if (record.modId == null) record.modId = namespaceOf(record.blockId);
        ores.ores.put(record.blockId, record);
        markDirty();
    }

    public synchronized void upsertItem(DbModel.ItemRecord record) {
        if (record == null || record.itemId == null) return;
        if (record.modId == null) record.modId = namespaceOf(record.itemId);
        items.items.put(record.itemId, record);
        markDirty();
    }

    /**
     * Overwrite the active ore snapshot (legacy {@code AutoDiscoveryCache.save}
     * semantics). Rows whose mod is absent keep their stored data but are not
     * reactivated.
     */
    public synchronized void replaceActiveOres(Collection<DbModel.OreRecord> snapshot) {
        Set<String> ids = new HashSet<>();
        if (snapshot != null) {
            for (DbModel.OreRecord r : snapshot) if (r != null && r.blockId != null) ids.add(r.blockId);
        }
        for (DbModel.OreRecord r : ores.ores.values()) {
            if (r.present && !ids.contains(r.blockId)) r.present = false;
        }
        if (snapshot != null) {
            for (DbModel.OreRecord r : snapshot) {
                if (r == null || r.blockId == null) continue;
                if (r.modId == null) r.modId = namespaceOf(r.blockId);
                r.present = true;
                ores.ores.put(r.blockId, r);
            }
        }
        markDirty();
    }

    public synchronized Set<String> getPresentModIds() {
        Set<String> result = new TreeSet<>();
        for (DbModel.ModRecord rec : mods.mods.values()) {
            if (rec.present) result.add(rec.modId);
        }
        return result;
    }

    public synchronized Map<String, String> getSavedModVersions() {
        Map<String, String> result = new TreeMap<>();
        for (DbModel.ModRecord rec : mods.mods.values()) {
            if (rec.version != null) result.put(rec.modId, rec.version);
        }
        return result;
    }

    public synchronized void applyModVersions(Map<String, String> versions) {
        if (versions == null) return;
        for (Map.Entry<String, String> e : versions.entrySet()) {
            DbModel.ModRecord rec = mods.mods.get(e.getKey());
            if (rec != null) rec.version = e.getValue();
        }
        markDirty();
    }

    public synchronized int getModCount() {
        return mods.mods.size();
    }

    public synchronized int getTotalOreCount() {
        return ores.ores.size();
    }

    public synchronized int getTotalItemCount() {
        return items.items.size();
    }

    public synchronized int getActiveOreCount() {
        return countActiveOres();
    }

    public synchronized int getActiveItemCount() {
        return countActiveItems();
    }

    public synchronized int getAbsentOreCount() {
        return countAbsentOres();
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Persist
    // ═══════════════════════════════════════════════════════════════════

    public synchronized boolean save() {
        long startNs = System.nanoTime();

        mods.schemaVersion = SCHEMA_VERSION;
        ores.schemaVersion = SCHEMA_VERSION;
        items.schemaVersion = SCHEMA_VERSION;
        long now = System.currentTimeMillis();
        mods.generatedAt = now;
        ores.generatedAt = now;
        items.generatedAt = now;

        for (DbModel.ModRecord rec : mods.mods.values()) {
            rec.oreCount = countOres(rec.modId, true);
            rec.itemCount = countItems(rec.modId, true);
        }

        startup = buildStartupCache();

        // Write data files first and mods.json last: mods.json acts as the
        // commit marker, so a crash mid-save leaves the previous mod state and
        // the next launch re-detects (and repairs) any changed mods.
        boolean ok = CacheJson.write(itemsPath, items);
        ok &= CacheJson.write(oresPath, ores);

        timings.put("save", ms(System.nanoTime() - startNs));
        startup.stageTimingsMs = new TreeMap<>(timings);
        ok &= CacheJson.write(startupPath, startup);
        ok &= CacheJson.write(modsPath, mods);

        if (!ok) {
            dirty = true;
            LOGGER.error("Ore database save FAILED; keeping dirty state for retry");
            return false;
        }
        dirty = false;
        LOGGER.info("Ore database saved: {} mods, {} ores ({} active, {} absent), {} items [{} ms]",
                mods.mods.size(), ores.ores.size(), countActiveOres(), countAbsentOres(),
                items.items.size(), timings.get("save"));
        return true;
    }

    private DbModel.StartupCache buildStartupCache() {
        DbModel.StartupCache snapshot = new DbModel.StartupCache();
        snapshot.schemaVersion = SCHEMA_VERSION;
        snapshot.generatedAt = System.currentTimeMillis();
        snapshot.minecraftVersion = SharedConstants.VERSION_STRING;
        snapshot.forgeVersion = detectForgeVersion();
        snapshot.modCount = mods.mods.size();
        snapshot.oreCount = countActiveOres();
        snapshot.itemCount = countActiveItems();
        snapshot.absentOreCount = countAbsentOres();
        snapshot.stageTimingsMs = new TreeMap<>(timings);

        for (DbModel.ModRecord rec : mods.mods.values()) {
            if (rec.version != null) snapshot.modVersions.put(rec.modId, rec.version);
            if (rec.contentHash != null) snapshot.modFingerprints.put(rec.modId, rec.contentHash);
            if (rec.lastScanReason != null) snapshot.lastScanReasons.put(rec.modId, rec.lastScanReason);
        }
        return snapshot;
    }

    private String detectForgeVersion() {
        try {
            for (var modInfo : ModList.get().getMods()) {
                if ("forge".equals(modInfo.getModId())) return modInfo.getVersion().toString();
            }
        } catch (Throwable ignored) {
            // best effort only
        }
        return "unknown";
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Helpers
    // ═══════════════════════════════════════════════════════════════════

    private int countActiveOres() {
        int count = 0;
        for (DbModel.OreRecord record : ores.ores.values()) {
            if (record.present && isModPresent(record.modId)) count++;
        }
        return count;
    }

    private int countAbsentOres() {
        int count = 0;
        for (DbModel.OreRecord record : ores.ores.values()) {
            if (!(record.present && isModPresent(record.modId))) count++;
        }
        return count;
    }

    private int countActiveItems() {
        int count = 0;
        for (DbModel.ItemRecord record : items.items.values()) {
            if (record.present && isModPresent(record.modId)) count++;
        }
        return count;
    }

    private int countOres(String modId, boolean presentOnly) {
        int count = 0;
        for (DbModel.OreRecord record : ores.ores.values()) {
            if (!modId.equals(record.modId)) continue;
            if (presentOnly && !record.present) continue;
            count++;
        }
        return count;
    }

    private int countItems(String modId, boolean presentOnly) {
        int count = 0;
        for (DbModel.ItemRecord record : items.items.values()) {
            if (!modId.equals(record.modId)) continue;
            if (presentOnly && !record.present) continue;
            count++;
        }
        return count;
    }

    private void markDirty() {
        dirty = true;
    }

    @SuppressWarnings("unused")
    private boolean isDirty() {
        return dirty;
    }

    public static String namespaceOf(String resourceId) {
        if (resourceId == null) return "unknown";
        int colon = resourceId.indexOf(':');
        return colon > 0 ? resourceId.substring(0, colon) : "minecraft";
    }

    private static String namespacePath(String resourceId) {
        if (resourceId == null) return "";
        int colon = resourceId.indexOf(':');
        return colon >= 0 ? resourceId.substring(colon + 1) : resourceId;
    }

    private static String safe(String value) {
        return value == null ? "?" : value;
    }

    private static long ms(long nanos) {
        return nanos / 1_000_000L;
    }
}
