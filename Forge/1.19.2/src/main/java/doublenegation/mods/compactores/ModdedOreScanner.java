package doublenegation.mods.compactores;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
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
 * Scans the full Forge block registry for ore blocks.
 * <p>
 * Called during FMLCommonSetupEvent — at this point ALL mods have registered
 * their blocks, so we see the complete registry. Tags may or may not be loaded.
 * <p>
 * Results:
 * 1. Saved to _auto_discovered.json (persistent cache for next launch)
 * 2. TOML configs generated (for user customization)
 */
public class ModdedOreScanner {

    private static final Logger LOGGER = LogManager.getLogger();

    /** forge:ores tag — may not be populated during commonSetup */
    private static final TagKey<Block> FORGE_ORES_TAG =
            TagKey.create(Registry.BLOCK_REGISTRY, new ResourceLocation("forge", "ores"));

    // ═══════════════════════════════════════════════════════════════════
    //  PRE-REGISTRATION: Scan mod JARs (available during mod construction)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Pre-registration scan: look inside installed mod JARs for blockstate files
     * with ore-like names. Called during mod construction BEFORE Forge registry
     * is populated. This allows us to discover modded ores and register compact
     * versions immediately on the FIRST launch — no restart needed.
     *
     * @return list of ore entries discovered from mod JAR assets
     */
    public static List<AutoDiscoveryCache.OreEntry> scanModJars() {
        List<AutoDiscoveryCache.OreEntry> results = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        int scannedJars = 0;
        int skippedJars = 0;

        // Collect loaded mod IDs (to filter relevant namespaces)
        Set<String> loadedModIds = new HashSet<>();
        for (var modInfo : ModList.get().getMods()) {
            loadedModIds.add(modInfo.getModId());
        }

        // Scan mod JARs directly from the mods directory using standard ZipFile
        // (Forge's virtual filesystem doesn't support DirectoryStream properly)
        Path modsDir = FMLPaths.MODSDIR.get();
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

                        // Match: assets/<modid>/blockstates/<blockname>.json
                        if (!name.startsWith("assets/") || !name.endsWith(".json")) continue;
                        if (!name.contains("/blockstates/")) continue;

                        String[] parts = name.split("/");
                        if (parts.length != 4) continue;
                        if (!"assets".equals(parts[0]) || !"blockstates".equals(parts[2])) continue;

                        String modId = parts[1];
                        String blockName = parts[3].substring(0, parts[3].length() - 5);

                        // Skip non-content / our own mod
                        if ("minecraft".equals(modId) || "forge".equals(modId)
                                || CompactOres.MOD_ID.equals(modId)) continue;

                        // Only include if the mod is actually loaded
                        if (!loadedModIds.contains(modId)) continue;

                        if (!isLikelyOreByName(blockName)) continue;

                        String fullId = modId + ":" + blockName;
                        if (seenIds.contains(fullId)) continue;
                        seenIds.add(fullId);

                        String oreTexture = modId + ":block/" + blockName;
                        String rockTexture = guessRockTexture(new ResourceLocation(fullId));

                        results.add(new AutoDiscoveryCache.OreEntry(fullId, oreTexture, rockTexture));
                        modsInThisJar.add(modId);
                        LOGGER.info("JAR scan: found ore '{}' in {}", fullId, jarPath.getFileName());
                    }

                    if (!modsInThisJar.isEmpty()) {
                        scannedJars++;
                    } else {
                        skippedJars++;
                    }
                } catch (Exception e) {
                    LOGGER.debug("Failed to scan {}: {}", jarPath.getFileName(), e.getMessage());
                    skippedJars++;
                }
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to list mods directory: {}", e.getMessage());
        }

        LOGGER.info("Compact Ores JAR scan: found {} ore-like blocks from {} JARs ({} without ores)",
                results.size(), scannedJars, skippedJars);
        return results;
    }

    // ═══════════════════════════════════════════════════════════════════
    //  POST-REGISTRATION: Scan Forge registry (available in commonSetup)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Scan the full Forge block registry and return all ore-like blocks
     * (excluding vanilla minecraft and our own compact ores).
     */
    public static List<AutoDiscoveryCache.OreEntry> scanRegistry() {
        List<AutoDiscoveryCache.OreEntry> results = new ArrayList<>();
        int tagHits = 0, nameHits = 0, skipped = 0;

        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            if (block instanceof EntityBlock) { skipped++; continue; }
            String modId = blockId.getNamespace();

            // Skip vanilla and our own blocks
            if ("minecraft".equals(modId) || CompactOres.MOD_ID.equals(modId)) continue;

            // Check if it looks like an ore
            boolean isOre = false;
            String reason = "";

            // 1. Try forge:ores tag (may work if tags are loaded)
            try {
                if (block.defaultBlockState().is(FORGE_ORES_TAG)) {
                    isOre = true;
                    reason = "forge:ores tag";
                    tagHits++;
                }
            } catch (Exception ignored) {}

            // 2. Name heuristic (always works)
            if (!isOre && isLikelyOreByName(blockId.getPath())) {
                isOre = true;
                reason = "name heuristic";
                nameHits++;
            }

            if (!isOre) {
                skipped++;
                continue;
            }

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

    /**
     * Check if a block path looks like an ore by name patterns.
     * Broad but conservative — avoids storage blocks, machines, etc.
     */
    public static boolean isLikelyOreByName(String path) {
        // Hardcoded special cases
        if ("ancient_debris".equals(path)) return true;

        // Must contain "ore" in a recognizable pattern
        if (path.endsWith("_ore") || path.endsWith("_ores")
                || path.startsWith("ore_")
                || path.contains("_ore_") || path.contains("_ores_")) {
            // Exclude storage/processing blocks
            return !path.contains("storage") && !path.contains("crusher")
                    && !path.contains("grinder") && !path.contains("washer");
        }

        return false;
    }

    /**
     * Full isLikelyOre check including tag (for use in screens etc.)
     */
    public static boolean isLikelyOre(Block block, ResourceLocation blockId) {
        if (block instanceof EntityBlock) return false;
        try {
            if (block.defaultBlockState().is(FORGE_ORES_TAG)) return true;
        } catch (Exception ignored) {}

        return isLikelyOreByName(blockId.getPath());
    }

    /**
     * Generate TOML config files for any modded ores that don't already have one.
     * These files allow users to customize ore settings.
     *
     * @return number of new config files written
     */
    public static int generateMissingConfigs(List<AutoDiscoveryCache.OreEntry> discoveredOres,
                                              Set<String> existingOreIds,
                                              Set<String> disabledOreIds) {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("compactores");

        // Collect which mod IDs already have config files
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

        // Group new ores by mod ID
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
            sb.append("# Mod: ").append(modId).append("\n");
            sb.append("# Edit as needed. Delete this file to regenerate.\n\n");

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

    /**
     * Get all currently configured ore IDs from loaded configs.
     */
    public static Set<String> getConfiguredOreIds() {
        Set<String> ids = new HashSet<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            ids.add(ore.getBaseBlockId());
        }
        return ids;
    }

    /**
     * Best-effort guess at rock (background) texture based on ore name.
     */
    public static String guessRockTexture(ResourceLocation blockId) {
        String path = blockId.getPath();
        if (path.contains("deepslate"))     return "minecraft:block/deepslate";
        if (path.contains("nether") || path.contains("netherrack"))
                                             return "minecraft:block/netherrack";
        if (path.contains("end"))           return "minecraft:block/end_stone";
        if (path.contains("blackstone"))    return "minecraft:block/blackstone";
        if (path.contains("sand"))          return "minecraft:block/sand";
        if (path.contains("gravel"))        return "minecraft:block/gravel";
        return "minecraft:block/stone";
    }
}
