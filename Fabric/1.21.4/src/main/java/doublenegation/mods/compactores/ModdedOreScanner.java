package doublenegation.mods.compactores;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Scans the block registry and mod JARs for ore blocks.
 */
public class ModdedOreScanner {

    private static final Logger LOGGER = LogManager.getLogger();

    /** c:ores tag (Common tags convention for Fabric) */
    private static final TagKey<Block> COMMON_ORES_TAG =
            TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores"));

    public static List<AutoDiscoveryCache.OreEntry> scanModJars() {
        List<AutoDiscoveryCache.OreEntry> results = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int scannedJars = 0;
        int skippedJars = 0;

        Set<String> loadedModIds = new HashSet<>();
        for (var modContainer : FabricLoader.getInstance().getAllMods()) {
            loadedModIds.add(modContainer.getMetadata().getId());
        }

        Path modsDir = FabricLoader.getInstance().getGameDir().resolve("mods");
        LOGGER.info("JAR scan: mods directory = {}", modsDir);

        if (!Files.isDirectory(modsDir)) {
            LOGGER.warn("JAR scan: mods directory not found!");
            return results;
        }

        try (DirectoryStream<Path> jarStream = Files.newDirectoryStream(modsDir, "*.jar")) {
            for (Path jarPath : jarStream) {
                try (ZipFile zip = new ZipFile(jarPath.toFile())) {
                    Set<String> modsInThisJar = new HashSet<>();
                    Enumeration<? extends ZipEntry> entries = zip.entries();

                    while (entries.hasMoreElements()) {
                        ZipEntry entry = entries.nextElement();
                        String name = entry.getName();

                        if (!name.startsWith("assets/") || !name.endsWith(".json")) continue;
                        if (!name.contains("/blockstates/")) continue;

                        String[] parts = name.split("/");
                        if (parts.length != 4) continue;
                        if (!"assets".equals(parts[0]) || !"blockstates".equals(parts[2])) continue;

                        String modId = parts[1];
                        String blockName = parts[3].substring(0, parts[3].length() - 5);

                        if ("minecraft".equals(modId) || "fabric".equals(modId)
                                || CompactOres.MOD_ID.equals(modId)) continue;
                        if (!loadedModIds.contains(modId)) continue;
                        if (!isLikelyOreByName(blockName)) continue;

                        String fullId = modId + ":" + blockName;
                        if (seenIds.contains(fullId)) continue;
                        seenIds.add(fullId);

                        String oreTexture = modId + ":block/" + blockName;
                        String rockTexture = guessRockTexture(ResourceLocation.parse(fullId));

                        results.add(new AutoDiscoveryCache.OreEntry(fullId, oreTexture, rockTexture));
                        modsInThisJar.add(modId);
                        LOGGER.info("JAR scan: found ore '{}' in {}", fullId, jarPath.getFileName());
                    }

                    if (!modsInThisJar.isEmpty()) scannedJars++;
                    else skippedJars++;
                } catch (Exception e) {
                    LOGGER.debug("Failed to scan {}: {}", jarPath.getFileName(), e.getMessage());
                    skippedJars++;
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to list mods directory: {}", e.getMessage());
        }

        LOGGER.info("Compact Ores JAR scan: found {} ores from {} JARs ({} without ores)",
                results.size(), scannedJars, skippedJars);
        return results;
    }

    public static List<AutoDiscoveryCache.OreEntry> scanRegistry() {
        List<AutoDiscoveryCache.OreEntry> results = new ArrayList<>();
        int tagHits = 0, nameHits = 0, skipped = 0;

        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            if (block instanceof EntityBlock) { skipped++; continue; }
            String modId = blockId.getNamespace();

            if ("minecraft".equals(modId) || CompactOres.MOD_ID.equals(modId)) continue;

            boolean isOre = false;
            String reason = "";

            try {
                if (block.defaultBlockState().is(COMMON_ORES_TAG)) {
                    isOre = true;
                    reason = "c:ores tag";
                    tagHits++;
                }
            } catch (Exception ignored) {}

            if (!isOre && isLikelyOreByName(blockId.getPath())) {
                isOre = true;
                reason = "name heuristic";
                nameHits++;
            }

            if (!isOre) { skipped++; continue; }

            String fullId = blockId.toString();
            String oreTexture = modId + ":block/" + blockId.getPath();
            String rockTexture = guessRockTexture(blockId);

            results.add(new AutoDiscoveryCache.OreEntry(fullId, oreTexture, rockTexture));
            LOGGER.debug("Detected ore: {} ({})", fullId, reason);
        }

        LOGGER.info("Compact Ores scan: {} ores detected ({} by tag, {} by name), {} blocks skipped",
                results.size(), tagHits, nameHits, skipped);
        return results;
    }

    public static boolean isLikelyOreByName(String path) {
        if ("ancient_debris".equals(path)) return true;
        if (path.endsWith("_ore") || path.endsWith("_ores")
                || path.startsWith("ore_")
                || path.contains("_ore_") || path.contains("_ores_")) {
            return !path.contains("storage") && !path.contains("crusher")
                    && !path.contains("grinder") && !path.contains("washer");
        }
        return false;
    }

    public static boolean isLikelyOre(Block block, ResourceLocation blockId) {
        if (block instanceof EntityBlock) return false;
        try {
            if (block.defaultBlockState().is(COMMON_ORES_TAG)) return true;
        } catch (Exception ignored) {}
        return isLikelyOreByName(blockId.getPath());
    }

    public static int generateMissingConfigs(List<AutoDiscoveryCache.OreEntry> discoveredOres,
                                              Set<String> existingOreIds,
                                              Set<String> disabledOreIds) {
        Path configDir = FabricLoader.getInstance().getConfigDir().resolve("compactores");
        Set<String> modsWithConfig = new HashSet<>();
        modsWithConfig.add("minecraft");
        modsWithConfig.add("_global");
        if (Files.exists(configDir)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(configDir, "*.toml")) {
                for (Path file : stream) {
                    modsWithConfig.add(file.getFileName().toString().replace(".toml", ""));
                }
            } catch (IOException e) {
                LOGGER.warn("Failed to list config dir", e);
            }
        }

        Map<String, List<AutoDiscoveryCache.OreEntry>> newOresByMod = new LinkedHashMap<>();
        for (AutoDiscoveryCache.OreEntry entry : discoveredOres) {
            if (existingOreIds.contains(entry.blockId)) continue;
            if (disabledOreIds.contains(entry.blockId)) continue;
            String modId = entry.blockId.contains(":")
                    ? entry.blockId.substring(0, entry.blockId.indexOf(':')) : "minecraft";
            if (modsWithConfig.contains(modId)) continue;
            newOresByMod.computeIfAbsent(modId, k -> new ArrayList<>()).add(entry);
        }

        if (newOresByMod.isEmpty()) return 0;

        try { Files.createDirectories(configDir); } catch (IOException e) {
            LOGGER.error("Cannot create config directory", e);
            return 0;
        }

        int written = 0;
        for (var e : newOresByMod.entrySet()) {
            String modId = e.getKey();
            List<AutoDiscoveryCache.OreEntry> ores = e.getValue();

            Path cfgFile = configDir.resolve(modId + ".toml");
            StringBuilder sb = new StringBuilder();
            sb.append("# Auto-generated by Compact Ores Port\n");
            sb.append("# Mod: ").append(modId).append("\n\n");

            for (AutoDiscoveryCache.OreEntry ore : ores) {
                sb.append("[\"").append(ore.blockId).append("\"]\n");
                sb.append("oreTexture = \"").append(ore.oreTexture).append("\"\n");
                if (ore.rockTexture != null) {
                    sb.append("rockTexture = \"").append(ore.rockTexture).append("\"\n");
                }
                sb.append('\n');
            }

            try {
                Files.writeString(cfgFile, sb.toString());
                written++;
                LOGGER.info("Compact Ores: Generated config for {} ({} ores)", modId, ores.size());
            } catch (IOException ex) {
                LOGGER.error("Failed to write config for {}", modId, ex);
            }
        }
        return written;
    }

    public static Set<String> getConfiguredOreIds() {
        Set<String> ids = new HashSet<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            ids.add(ore.getBaseBlockId());
        }
        return ids;
    }

    public static String guessRockTexture(ResourceLocation blockId) {
        String path = blockId.getPath();
        String ns = blockId.getNamespace();

        // Known minecraft rock types
        if (path.contains("deepslate"))     return "minecraft:block/deepslate";
        if (path.contains("nether") || path.contains("netherrack"))
                                             return "minecraft:block/netherrack";
        if (path.contains("end"))           return "minecraft:block/end_stone";
        if (path.contains("blackstone"))    return "minecraft:block/blackstone";
        if (path.contains("sand"))          return "minecraft:block/sand";
        if (path.contains("gravel"))        return "minecraft:block/gravel";

        // For modded ores: strip ore suffix to extract rock prefix, then check registry
        if (!"minecraft".equals(ns)) {
            String[] oreSuffixes = {
                "_coal_ore", "_iron_ore", "_copper_ore", "_gold_ore",
                "_diamond_ore", "_emerald_ore", "_lapis_ore", "_redstone_ore",
                "_quartz_ore", "_ruby_ore", "_sapphire_ore", "_silver_ore",
                "_tin_ore", "_lead_ore", "_nickel_ore", "_zinc_ore",
                "_aluminum_ore", "_aluminium_ore", "_osmium_ore", "_uranium_ore",
                "_titanium_ore", "_tungsten_ore", "_platinum_ore",
                "_ore"  // generic fallback — must be last
            };
            for (String suffix : oreSuffixes) {
                if (path.endsWith(suffix)) {
                    String prefix = path.substring(0, path.length() - suffix.length());
                    if (!prefix.isEmpty()) {
                        ResourceLocation rockId = ResourceLocation.fromNamespaceAndPath(ns, prefix);
                        if (BuiltInRegistries.BLOCK.containsKey(rockId)) {
                            LOGGER.info("guessRockTexture: {} → {}:block/{} (registry match)",
                                    blockId, ns, prefix);
                            return ns + ":block/" + prefix;
                        }
                    }
                    break;
                }
            }
        }

        return "minecraft:block/stone";
    }
}
