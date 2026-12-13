package doublenegation.mods.compactores;

import doublenegation.mods.compactores.cachedb.DbModel;
import doublenegation.mods.compactores.cachedb.OreDatabase;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Scans the full Forge block registry for ore blocks.
 * <p>
 * Called during FMLCommonSetupEvent — at this point ALL mods have registered
 * their blocks, so we see the complete registry. Tags may or may not be loaded.
 * <p>
 * Results:
 * 1. Persisted in the incremental database under config/compactores/db
 * 2. TOML configs generated (for user customization)
 */
public class ModdedOreScanner {

    private static final Logger LOGGER = LogManager.getLogger();

    /** forge:ores tag — may not be populated during commonSetup */
    private static final TagKey<Block> FORGE_ORES_TAG =
            TagKey.create(Registries.BLOCK, new ResourceLocation("forge", "ores"));

    // ═══════════════════════════════════════════════════════════════════
    //  PRE-REGISTRATION: Scan mod JARs (available during mod construction)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Pre-registration scan: look inside the JARs of new/updated mods for
     * blockstate files with ore-like names. Called during mod construction
     * BEFORE the Forge registry is populated.
     * <p>
     * This is incremental: unchanged mods are never re-read; their entries are
     * reused from {@link OreDatabase}. Only the JARs of mods that were added,
     * updated or whose content fingerprint changed are opened.
     *
     * @return ore entries newly discovered from changed mod JARs this run
     */
    public static List<AutoDiscoveryCache.OreEntry> scanModJars() {
        long start = System.currentTimeMillis();
        List<DbModel.OreRecord> found = OreDatabase.get().scanChangedJars();
        List<AutoDiscoveryCache.OreEntry> results = new ArrayList<>(found.size());
        for (DbModel.OreRecord record : found) {
            results.add(new AutoDiscoveryCache.OreEntry(
                    record.blockId, record.oreTexture, record.rockTexture));
        }
        LOGGER.info("Compact Ores JAR scan: {} ore-like blocks from changed mods in {} ms",
                results.size(), System.currentTimeMillis() - start);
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
     * Detailed registry scan, filtered to a set of mod namespaces, producing
     * serializable ore/item records (textures + harvest data) for the database.
     *
     * @param modFilter namespaces to scan, or {@code null} to scan every mod
     */
    public static RegistryScanResult scanRegistryIncremental(Collection<String> modFilter) {
        RegistryScanResult result = new RegistryScanResult();
        Set<String> filter = modFilter == null ? null : new HashSet<>(modFilter);
        long now = System.currentTimeMillis();

        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            String modId = blockId.getNamespace();

            if (filter != null && !filter.contains(modId)) continue;
            if ("minecraft".equals(modId) || CompactOres.MOD_ID.equals(modId)) continue;
            if (block instanceof EntityBlock) { result.skipped++; continue; }

            boolean isOre = false;
            String source = "registry";

            try {
                if (block.defaultBlockState().is(FORGE_ORES_TAG)) {
                    isOre = true;
                    source = "tag";
                    result.tagHits++;
                }
            } catch (Exception ignored) {}

            if (!isOre && isLikelyOreByName(blockId.getPath())) {
                isOre = true;
                result.nameHits++;
            }

            if (!isOre) { result.skipped++; continue; }

            String fullId = blockId.toString();
            String oreTexture = modId + ":block/" + blockId.getPath();
            String rockTexture = guessRockTexture(blockId);

            DbModel.OreRecord ore = new DbModel.OreRecord();
            ore.blockId = fullId;
            ore.modId = modId;
            ore.oreTexture = oreTexture;
            ore.rockTexture = rockTexture;
            ore.source = source;
            ore.present = true;
            ore.lastSeen = now;
            readHarvestData(block, ore);
            result.ores.add(ore);
            result.entries.add(new AutoDiscoveryCache.OreEntry(fullId, oreTexture, rockTexture));

            var item = ForgeRegistries.ITEMS.getValue(blockId);
            if (item != null) {
                DbModel.ItemRecord itemRecord = new DbModel.ItemRecord();
                itemRecord.itemId = blockId.toString();
                itemRecord.modId = modId;
                itemRecord.texture = modId + ":item/" + blockId.getPath();
                itemRecord.present = true;
                itemRecord.lastSeen = now;
                result.items.add(itemRecord);
            }
        }

        LOGGER.info("Registry scan ({} mods): {} ores ({} tag, {} name), {} items, {} blocks skipped",
                filter == null ? "all" : String.valueOf(filter.size()), result.ores.size(),
                result.tagHits, result.nameHits, result.items.size(), result.skipped);
        return result;
    }

    /** Read 1.20.1 harvest data from block state/tags. Best effort, never throws. */
    private static void readHarvestData(Block block, DbModel.OreRecord ore) {
        try {
            BlockState state = block.defaultBlockState();
            ore.requiresCorrectTool = state.requiresCorrectToolForDrops();
            ore.destroyTime = block.defaultDestroyTime();
            ore.explosionResistance = block.getExplosionResistance();
        } catch (Throwable ignored) {
            // basic block properties unavailable: keep defaults
        }
        try {
            BlockState state = block.defaultBlockState();
            if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) ore.mineableTag = "pickaxe";
            else if (state.is(BlockTags.MINEABLE_WITH_AXE)) ore.mineableTag = "axe";
            else if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) ore.mineableTag = "shovel";
            else if (state.is(BlockTags.MINEABLE_WITH_HOE)) ore.mineableTag = "hoe";

            if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) ore.needsTool = "diamond";
            else if (state.is(BlockTags.NEEDS_IRON_TOOL)) ore.needsTool = "iron";
            else if (state.is(BlockTags.NEEDS_STONE_TOOL)) ore.needsTool = "stone";
        } catch (Throwable ignored) {
            // tags may not be bound this early; keep core fields only
        }
    }

    /** Result of a filtered registry scan. */
    public static class RegistryScanResult {
        public final List<DbModel.OreRecord> ores = new ArrayList<>();
        public final List<DbModel.ItemRecord> items = new ArrayList<>();
        public final List<AutoDiscoveryCache.OreEntry> entries = new ArrayList<>();
        public int tagHits;
        public int nameHits;
        public int skipped;
    }

    /**
     * Scan registry and auto-generate config files. Kept for backward compatibility.
     */
    public static int scanAndGenerateConfigs(Set<String> existingOreIds) {
        List<AutoDiscoveryCache.OreEntry> allFound = scanRegistry();
        return generateMissingConfigs(allFound, existingOreIds);
    }

    /**
     * Check if a block path looks like an ore by name patterns.
     * Broad but conservative — avoids storage blocks, machines, etc.
     */
    public static boolean isLikelyOreByName(String path) {
        // Hardcoded special cases
        if ("ancient_debris".equals(path)) return true;

        // GregTech-style mineral sands (e.g. basalt_mineral_sand, granite_mineral_sand)
        if (path.contains("mineral_sand")) return true;

        // Must contain "ore" in a recognizable pattern
        if (path.endsWith("_ore") || path.endsWith("_ores")
                || path.startsWith("ore_")
                || path.contains("_ore_") || path.contains("_ores_")) {
            // Exclude storage/processing/machine blocks
            return !path.contains("storage") && !path.contains("crusher")
                    && !path.contains("grinder") && !path.contains("washer")
                    && !path.contains("miner") && !path.contains("machine")
                    && !path.contains("drill") && !path.contains("pump")
                    && !path.contains("scanner") && !path.contains("detector")
                    && !path.contains("processor") && !path.contains("smelter")
                    && !path.contains("furnace") && !path.contains("macerator")
                    && !path.contains("centrifuge") && !path.contains("electrolyzer")
                    && !path.contains("press") && !path.contains("extractor")
                    && !path.contains("compressor") && !path.contains("mixer")
                    && !path.contains("hammer") && !path.contains("bench")
                    && !path.contains("table") && !path.contains("station")
                    && !path.contains("generator") && !path.contains("boiler")
                    && !path.contains("controller") && !path.contains("conveyor")
                    && !path.contains("sensor") && !path.contains("filter")
                    && !path.contains("pipe") && !path.contains("cable")
                    && !path.contains("hatch") && !path.contains("bus")
                    && !path.contains("casing") && !path.contains("coil")
                    // Industrial Foregoing: "ore laser base" is a machine.
                    && !path.contains("laser")
                    // Industrial Foregoing: raw/fermented ore meat are fluid blocks.
                    && !path.contains("meat");
        }

        return false;
    }

    /**
     * Full isLikelyOre check including tag + name heuristic.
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
     *
     * @return number of new config files written
     */
    public static int generateMissingConfigs(List<AutoDiscoveryCache.OreEntry> discoveredOres,
                                              Set<String> existingOreIds) {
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
        Set<String> disabled = AutoDiscoveryCache.loadDisabled();
        Map<String, List<AutoDiscoveryCache.OreEntry>> newOresByMod = new LinkedHashMap<>();
        for (AutoDiscoveryCache.OreEntry entry : discoveredOres) {
            if (existingOreIds.contains(entry.blockId)) continue;
            if (disabled.contains(entry.blockId) || CompactOreRegistry.isSuppressed(entry.blockId)) continue;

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
        if (path.contains("end_stone") || path.startsWith("end_"))
                                             return "minecraft:block/end_stone";
        if (path.contains("blackstone"))    return "minecraft:block/blackstone";
        // GregTech rock variants
        if (path.startsWith("red_granite_") || path.contains("_red_granite_"))
                                             return "minecraft:block/granite"; // best vanilla approximation
        if (path.startsWith("granite_") || path.contains("_granite_") || path.contains("granitic"))
                                             return "minecraft:block/granite";
        if (path.startsWith("diorite_") || path.contains("_diorite_"))
                                             return "minecraft:block/diorite";
        if (path.startsWith("andesite_") || path.contains("_andesite_"))
                                             return "minecraft:block/andesite";
        if (path.startsWith("marble_") || path.contains("_marble_"))
                                             return "minecraft:block/calcite"; // closest vanilla block
        if (path.startsWith("tuff_") || path.contains("_tuff_"))
                                             return "minecraft:block/tuff";
        if (path.contains("basalt") || path.contains("basaltic"))
                                            return "minecraft:block/basalt_side";
        if (path.contains("red_sand"))      return "minecraft:block/red_sand";
        if (path.contains("sand"))          return "minecraft:block/sand";
        if (path.contains("gravel"))        return "minecraft:block/gravel";
        return "minecraft:block/stone";
    }
}
