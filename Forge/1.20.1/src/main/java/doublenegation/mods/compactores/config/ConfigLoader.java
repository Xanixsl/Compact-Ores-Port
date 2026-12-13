package doublenegation.mods.compactores.config;

import doublenegation.mods.compactores.CompactOre;
import doublenegation.mods.compactores.CompactOres;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;

/**
 * Loads all Compact Ores config files and builds CompactOre instances.
 * Config directory: .minecraft/config/compactores/
 * Default configs are extracted from the JAR on first run.
 */
public class ConfigLoader {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String CONFIG_DIR = "compactores";

    /**
     * Load all ores from config files.
     * @return sorted list of CompactOre instances
     */
    public static List<CompactOre> loadOres() {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve(CONFIG_DIR);

        // Extract default configs if directory doesn't exist
        if (!Files.exists(configDir)) {
            extractDefaultConfigs(configDir);
        }

        // Load all .toml files
        List<ConfigFile> configFiles = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(configDir, "*.toml")) {
            for (Path file : stream) {
                configFiles.add(new ConfigFile(file));
            }
        } catch (IOException e) {
            LOGGER.error("Failed to read config directory: {}", configDir, e);
            return Collections.emptyList();
        }

        // Collect global settings (from _global.toml or any file with !global)
        Map<String, Object> globalSettings = new HashMap<>();
        for (ConfigFile cf : configFiles) {
            if (cf.hasGlobalConfig()) {
                // Later files override earlier ones for global
                globalSettings.putAll(cf.getGlobalConfig());
            }
        }

        // Build ores
        List<CompactOre> result = new ArrayList<>();
        Set<String> seenOres = new HashSet<>();

        for (ConfigFile cf : configFiles) {
            Map<String, Object> localConfig = cf.getLocalConfig();

            for (Map.Entry<String, Map<String, Object>> entry : cf.getOres().entrySet()) {
                String oreId = entry.getKey();
                Map<String, Object> oreConfig = entry.getValue();

                if (seenOres.contains(oreId)) {
                    LOGGER.warn("Duplicate ore definition: {} (skipping)", oreId);
                    continue;
                }

                // Check if the mod is loaded
                String modId = oreId.contains(":") ? oreId.substring(0, oreId.indexOf(':')) : "minecraft";
                if (!"minecraft".equals(modId) && !ModList.get().isLoaded(modId)) {
                    LOGGER.debug("Skipping ore {} - mod {} is not loaded", oreId, modId);
                    continue;
                }

                seenOres.add(oreId);

                // Guard against invalid TOML section keys. A malformed resource
                // location must never abort the whole config load.
                if (ResourceLocation.tryParse(oreId) == null) {
                    LOGGER.warn("Skipping ore '{}' in {} - invalid resource location", oreId, cf.getFileName());
                    continue;
                }

                try {
                    OreBuilder builder = new OreBuilder(oreId);

                    // Apply global settings
                    applyGlobal(builder, globalSettings);
                    // Apply local settings
                    applyLocal(builder, localConfig, cf.getFileName());
                    // Apply per-ore settings
                    applyOre(builder, oreConfig, cf.getFileName());

                    CompactOre ore = builder.build();
                    result.add(ore);
                    LOGGER.debug("Loaded compact ore: {}", ore);
                } catch (Exception e) {
                    // A malformed value (bad number/boolean, etc.) must not crash
                    // the load; log the offending ore and move on.
                    LOGGER.warn("Skipping ore '{}' in {} - invalid config: {}",
                            oreId, cf.getFileName(), e.toString());
                }
            }
        }

        Collections.sort(result);
        LOGGER.info("Compact Ores Port: Loaded {} ore types from config", result.size());
        return result;
    }

    private static void applyGlobal(OreBuilder builder, Map<String, Object> global) {
        if (global.containsKey("minRolls"))
            builder.globalMinRolls(toInt(global.get("minRolls")));
        if (global.containsKey("maxRolls"))
            builder.globalMaxRolls(toInt(global.get("maxRolls")));
        if (global.containsKey("spawnProbability"))
            builder.globalSpawnProbability(toFloat(global.get("spawnProbability")));
        if (global.containsKey("generateTexture"))
            builder.globalGenerateTexture((Boolean) global.get("generateTexture"));
        if (global.containsKey("maxOreLayerColorDiff"))
            builder.globalMaxOreLayerColorDiff(toInt(global.get("maxOreLayerColorDiff")));
        if (global.containsKey("retrogen"))
            builder.globalRetrogen((Boolean) global.get("retrogen"));
        if (global.containsKey("useGetDrops"))
            builder.globalUseGetDrops((Boolean) global.get("useGetDrops"));
        if (global.containsKey("lateGeneration"))
            builder.globalLateGeneration((Boolean) global.get("lateGeneration"));
    }

    private static void applyLocal(OreBuilder builder, Map<String, Object> local, String fileName) {
        if (local.containsKey("minRolls"))
            builder.localMinRolls(toInt(local.get("minRolls")));
        if (local.containsKey("maxRolls"))
            builder.localMaxRolls(toInt(local.get("maxRolls")));
        if (local.containsKey("spawnProbability"))
            builder.localSpawnProbability(toFloat(local.get("spawnProbability")));
        if (local.containsKey("generateTexture"))
            builder.localGenerateTexture((Boolean) local.get("generateTexture"));
        if (local.containsKey("maxOreLayerColorDiff"))
            builder.localMaxOreLayerColorDiff(toInt(local.get("maxOreLayerColorDiff")));
        if (local.containsKey("retrogen"))
            builder.localRetrogen((Boolean) local.get("retrogen"));
        if (local.containsKey("useGetDrops"))
            builder.localUseGetDrops((Boolean) local.get("useGetDrops"));
        if (local.containsKey("lateGeneration"))
            builder.localLateGeneration((Boolean) local.get("lateGeneration"));
        if (local.containsKey("oreTexture"))
            builder.localOreTexture(resolveTextureLoc(local.get("oreTexture").toString(), fileName));
        if (local.containsKey("rockTexture"))
            builder.localRockTexture(resolveTextureLoc(local.get("rockTexture").toString(), fileName));
    }

    private static void applyOre(OreBuilder builder, Map<String, Object> ore, String fileName) {
        if (ore.containsKey("minRolls"))
            builder.minRolls(toInt(ore.get("minRolls")));
        if (ore.containsKey("maxRolls"))
            builder.maxRolls(toInt(ore.get("maxRolls")));
        if (ore.containsKey("spawnProbability"))
            builder.spawnProbability(toFloat(ore.get("spawnProbability")));
        if (ore.containsKey("generateTexture"))
            builder.generateTexture((Boolean) ore.get("generateTexture"));
        if (ore.containsKey("maxOreLayerColorDiff"))
            builder.maxOreLayerColorDiff(toInt(ore.get("maxOreLayerColorDiff")));
        if (ore.containsKey("retrogen"))
            builder.retrogen((Boolean) ore.get("retrogen"));
        if (ore.containsKey("useGetDrops"))
            builder.useGetDrops((Boolean) ore.get("useGetDrops"));
        if (ore.containsKey("lateGeneration"))
            builder.lateGeneration((Boolean) ore.get("lateGeneration"));
        if (ore.containsKey("oreTexture"))
            builder.oreTexture(resolveTextureLoc(ore.get("oreTexture").toString(), fileName));
        if (ore.containsKey("rockTexture"))
            builder.rockTexture(resolveTextureLoc(ore.get("rockTexture").toString(), fileName));
    }

    /**
     * Resolve texture resource location using same syntax as block IDs:
     * ":block/coal_ore" => "minecraft:block/coal_ore" if file is "minecraft"
     */
    private static String resolveTextureLoc(String loc, String fileName) {
        if (loc.startsWith(":")) {
            return fileName + loc;
        } else if (!loc.contains(":")) {
            return "minecraft:" + loc;
        }
        return loc;
    }

    private static int toInt(Object o) {
        if (o instanceof Number n) return n.intValue();
        return Integer.parseInt(o.toString());
    }

    private static float toFloat(Object o) {
        if (o instanceof Number n) return n.floatValue();
        return Float.parseFloat(o.toString());
    }

    /**
     * Mod ids that have a TOML file in the config directory. Used by the
     * startup merger to distinguish an intentionally removed ore from one
     * that has simply not been discovered yet.
     */
    public static Set<String> getConfiguredMods() {
        Set<String> mods = new HashSet<>();
        Path configDir = FMLPaths.CONFIGDIR.get().resolve(CONFIG_DIR);
        if (!Files.exists(configDir)) return mods;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(configDir, "*.toml")) {
            for (Path file : stream) {
                String name = file.getFileName().toString().replace(".toml", "");
                if (!"_global".equals(name)) mods.add(name);
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to list configured mods: {}", e.getMessage());
        }
        return mods;
    }

    /**
     * Extract default config files from JAR resources to the config directory.
     */
    private static void extractDefaultConfigs(Path configDir) {
        try {
            Files.createDirectories(configDir);

            // Read modid_list.txt from resources
            String[] defaultFiles;
            try (InputStream is = ConfigLoader.class.getResourceAsStream(
                    "/assets/compactores/default_config/modid_list.txt")) {
                if (is == null) {
                    LOGGER.error("Cannot find default_config/modid_list.txt in JAR");
                    return;
                }
                String content = new String(is.readAllBytes());
                defaultFiles = content.split("\\r?\\n");
            }

            for (String modId : defaultFiles) {
                modId = modId.trim();
                if (modId.isEmpty()) continue;
                String resourcePath = "/assets/compactores/default_config/configs/" + modId + ".toml";
                try (InputStream is = ConfigLoader.class.getResourceAsStream(resourcePath)) {
                    if (is != null) {
                        Path target = configDir.resolve(modId + ".toml");
                        Files.copy(is, target, StandardCopyOption.REPLACE_EXISTING);
                        LOGGER.info("Extracted default config: {}", target.getFileName());
                    } else {
                        LOGGER.warn("Default config not found in JAR: {}", resourcePath);
                    }
                }
            }
        } catch (IOException e) {
            LOGGER.error("Failed to extract default configs", e);
        }
    }
}
