package doublenegation.mods.compactores;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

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
                false,      // useGetDrops
                false       // lateGeneration
        );
    }

    // ── Disabled ores tracking ──────────────────────────────────────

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
            lines.add("# Compact Ores Port \u2014 disabled ore IDs");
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
