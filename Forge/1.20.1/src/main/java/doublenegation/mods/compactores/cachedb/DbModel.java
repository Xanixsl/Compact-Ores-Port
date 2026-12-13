package doublenegation.mods.compactores.cachedb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure serializable data model for the incremental mod/ore database.
 * <p>
 * Every class in here only holds JSON-friendly primitives, strings and maps so
 * the on-disk database never contains live registry objects. Gson can
 * serialize/deserialize these directly.
 */
public final class DbModel {

    private DbModel() {}

    /** One installed mod as seen on the previous scan. */
    public static class ModRecord {
        public String modId;
        public String version;
        public String jarName;
        public String jarPath;
        public long jarSize = -1L;
        public long jarModified = -1L;
        /** Content fingerprint of the JAR (namespace filtered, central-directory based). */
        public String contentHash;
        public boolean present = true;
        /** True until the registry stage has refreshed this mod's block/item data. */
        public boolean needsRegistryScan = true;
        public long firstSeen;
        public long lastSeen;
        public String lastScanReason;
        public int oreCount;
        public int itemCount;
        /** Rows that were active when this mod was last present (for absent/restore). */
        public List<String> activeOreIds = new ArrayList<>();
        public List<String> activeItemIds = new ArrayList<>();
    }

    /** A single known ore block (block id + textures + harvest data). */
    public static class OreRecord {
        public String blockId;
        public String modId;
        public String oreTexture;
        public String rockTexture;
        /** jar | registry | tag | legacy */
        public String source = "unknown";
        public boolean present = true;
        // Harvest data (1.20.1 uses tags rather than tool/level fields).
        public String mineableTag;   // pickaxe / axe / shovel / hoe
        public String needsTool;     // stone / iron / diamond
        public boolean requiresCorrectTool;
        public float destroyTime;
        public float explosionResistance;
        public long lastSeen;
    }

    /** A known item (normally the block item of an ore). */
    public static class ItemRecord {
        public String itemId;
        public String modId;
        public String texture;
        public boolean present = true;
        public long lastSeen;
    }

    /** Compact snapshot written for fast next-launch comparison/logging. */
    public static class StartupCache {
        public int schemaVersion;
        public long generatedAt;
        public String minecraftVersion;
        public String forgeVersion;
        public int modCount;
        public int oreCount;
        public int itemCount;
        public int absentOreCount;
        public Map<String, String> modVersions = new TreeMap<>();
        public Map<String, String> modFingerprints = new TreeMap<>();
        public Map<String, String> lastScanReasons = new TreeMap<>();
        public Map<String, Long> stageTimingsMs = new TreeMap<>();
    }

    /** mods.json */
    public static class ModsFile {
        public int schemaVersion;
        public long generatedAt;
        public Map<String, ModRecord> mods = new TreeMap<>();
    }

    /** ores.json */
    public static class OresFile {
        public int schemaVersion;
        public long generatedAt;
        public Map<String, OreRecord> ores = new TreeMap<>();
    }

    /** items.json */
    public static class ItemsFile {
        public int schemaVersion;
        public long generatedAt;
        public Map<String, ItemRecord> items = new TreeMap<>();
    }
}
