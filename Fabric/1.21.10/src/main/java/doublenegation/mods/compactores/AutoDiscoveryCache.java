package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * JSON-based persistent cache for auto-discovered modded ore block IDs.
 */
public class AutoDiscoveryCache {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type LIST_TYPE = new TypeToken<List<OreEntry>>() {}.getType();

    public static class OreEntry {
        public String blockId;
        public String oreTexture;
        public String rockTexture;

        public OreEntry() {}

        public OreEntry(String blockId, String oreTexture, String rockTexture) {
            this.blockId = blockId;
            this.oreTexture = oreTexture;
            this.rockTexture = rockTexture;
        }
    }

    private static Path getCachePath() {
        return FabricLoader.getInstance().getConfigDir().resolve("compactores").resolve("_auto_discovered.json");
    }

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
                LOGGER.info("Compact Ores: Loaded {} auto-discovered ores from cache", entries.size());
                return entries;
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to read auto-discovery cache: {}", e.getMessage());
        }
        return Collections.emptyList();
    }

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

    public static CompactOre toCompactOre(OreEntry entry) {
        String resourceName = "compactore__" + entry.blockId.replace(":", "__");
        return new CompactOre(
                entry.blockId, resourceName,
                3, 5, 0.1f,
                entry.oreTexture, entry.rockTexture,
                true, -3, true, false, false
        );
    }

    /**
     * Create a CompactOre from an auto-discovered entry, applying global config settings.
     */
    public static CompactOre toCompactOre(OreEntry entry, Map<String, Object> globalSettings) {
        String resourceName = "compactore__" + entry.blockId.replace(":", "__");
        int minRolls = getInt(globalSettings, "minRolls", 3);
        int maxRolls = getInt(globalSettings, "maxRolls", 5);
        float spawnProb = getFloat(globalSettings, "spawnProbability", 0.1f);
        boolean genTex = getBool(globalSettings, "generateTexture", true);
        int colorDiff = getInt(globalSettings, "maxOreLayerColorDiff", -3);
        boolean retrogen = getBool(globalSettings, "retrogen", true);
        boolean useGetDrops = getBool(globalSettings, "useGetDrops", false);
        boolean lateGen = getBool(globalSettings, "lateGeneration", false);
        return new CompactOre(
                entry.blockId, resourceName,
                minRolls, maxRolls, spawnProb,
                entry.oreTexture, entry.rockTexture,
                genTex, colorDiff, retrogen, useGetDrops, lateGen
        );
    }

    private static int getInt(Map<String, Object> m, String key, int def) {
        Object v = m.get(key);
        if (v instanceof Number n) return n.intValue();
        return def;
    }

    private static float getFloat(Map<String, Object> m, String key, float def) {
        Object v = m.get(key);
        if (v instanceof Number n) return n.floatValue();
        return def;
    }

    private static boolean getBool(Map<String, Object> m, String key, boolean def) {
        Object v = m.get(key);
        if (v instanceof Boolean b) return b;
        return def;
    }

    // ── Disabled ores tracking ──────────────────────────────────────

    private static Path getDisabledPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("compactores").resolve("disabled_ores.txt");
    }

    public static Set<String> loadDisabledOres() {
        Path path = getDisabledPath();
        if (!Files.exists(path)) return new HashSet<>();
        try {
            Set<String> result = new HashSet<>();
            for (String line : Files.readAllLines(path)) {
                line = line.trim();
                if (!line.isEmpty() && !line.startsWith("#")) {
                    result.add(line);
                }
            }
            if (!result.isEmpty()) {
                LOGGER.info("Loaded {} disabled ore IDs from disabled_ores.txt", result.size());
            }
            return result;
        } catch (Exception e) {
            LOGGER.warn("Failed to read disabled_ores.txt: {}", e.getMessage());
            return new HashSet<>();
        }
    }

    public static void saveDisabledOres(Set<String> disabledIds) {
        Path path = getDisabledPath();
        try {
            Files.createDirectories(path.getParent());
            List<String> lines = new ArrayList<>();
            lines.add("# Compact Ores Port — disabled ore IDs");
            lines.add("# Ores listed here will NOT be auto-discovered or registered");
            lines.add("# Edit in-game via Ore Configuration screen");
            lines.addAll(disabledIds.stream().sorted().collect(Collectors.toList()));
            Files.write(path, lines);
            LOGGER.info("Saved {} disabled ore IDs to disabled_ores.txt", disabledIds.size());
        } catch (IOException e) {
            LOGGER.error("Failed to save disabled_ores.txt", e);
        }
    }
}
