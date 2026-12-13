package doublenegation.mods.compactores;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Manages registration of compact ore blocks and items.
 * <p>
 * Two-phase registration:
 * 1. Config-based: DeferredRegister during mod construction (TOML + cache + JAR scan)
 * 2. Auto-discovery: RegisterEvent at LOW priority — scans ForgeRegistries.BLOCKS
 *    for ore-like blocks from other mods. Requires ordering="AFTER" dependencies
 *    in mods.toml to ensure target mods' blocks are registered first.
 */
public class CompactOreRegistry {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, CompactOres.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, CompactOres.MOD_ID);

    // ── Phase 1: DeferredRegister blocks (from config at startup) ──
    private static final Map<String, RegistryObject<Block>> DEFERRED_BLOCKS = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<Item>> DEFERRED_ITEMS = new LinkedHashMap<>();

    // ── Phase 2: Directly registered blocks (auto-discovered during RegisterEvent) ──
    private static final Map<String, Block> EXTRA_BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Item> EXTRA_ITEMS = new LinkedHashMap<>();

    // Ore data maps (updated on hot-reload)
    private static final Map<String, CompactOre> ORE_BY_BASE_BLOCK = new LinkedHashMap<>();
    private static final Map<String, CompactOre> ORE_BY_RESOURCE_NAME = new LinkedHashMap<>();

    /** Phase 2 placeholder ores (auto-discovered, not yet in config) */
    private static final Map<String, CompactOre> PLACEHOLDER_ORES = new LinkedHashMap<>();

    /** Phase 2 ores discovered during RegisterEvent — used for resource pack regeneration */
    private static final List<CompactOre> PHASE2_ORES = new ArrayList<>();

    private static final Set<String> REGISTERED_NAMES = new LinkedHashSet<>();

    /**
     * Base blocks which must never be auto-registered: disabled in the Ore
     * Config screen, or removed from an existing mod TOML config. Checked in
     * Phase 1, Phase 2 and hot-reload so a restart cannot resurrect them.
     */
    private static final Set<String> SUPPRESSED_BASE_IDS = new LinkedHashSet<>();

    private static List<CompactOre> allOres = new ArrayList<>();

    private static final Object SNAPSHOT_LOCK = new Object();
    private static volatile Snapshot snapshot = Snapshot.empty();

    private static final class Snapshot {
        final Map<String, CompactOre> byBaseBlock;
        final Map<String, CompactOre> byResourceName;
        final List<CompactOre> allOres;
        final Set<String> suppressed;

        private Snapshot(Map<String, CompactOre> byBaseBlock,
                         Map<String, CompactOre> byResourceName,
                         List<CompactOre> allOres,
                         Set<String> suppressed) {
            this.byBaseBlock = byBaseBlock;
            this.byResourceName = byResourceName;
            this.allOres = allOres;
            this.suppressed = suppressed;
        }

        static Snapshot empty() {
            return new Snapshot(Collections.emptyMap(), Collections.emptyMap(),
                    Collections.emptyList(), Collections.emptySet());
        }
    }

    private static void publishSnapshot() {
        synchronized (SNAPSHOT_LOCK) {
            Map<String, CompactOre> byBase = Collections.unmodifiableMap(
                    new LinkedHashMap<>(ORE_BY_BASE_BLOCK));
            Map<String, CompactOre> byResource = new LinkedHashMap<>(ORE_BY_RESOURCE_NAME);
            for (Map.Entry<String, CompactOre> e : PLACEHOLDER_ORES.entrySet()) {
                byResource.putIfAbsent(e.getKey(), e.getValue());
            }
            Set<String> suppressed = Collections.unmodifiableSet(
                    new LinkedHashSet<>(SUPPRESSED_BASE_IDS));
            List<CompactOre> ores = Collections.unmodifiableList(
                    new ArrayList<>(allOres));
            snapshot = new Snapshot(byBase, Collections.unmodifiableMap(byResource),
                    ores, suppressed);
        }
    }

    public static synchronized void setSuppressedBaseIds(Set<String> baseBlockIds) {
        SUPPRESSED_BASE_IDS.clear();
        if (baseBlockIds != null) SUPPRESSED_BASE_IDS.addAll(baseBlockIds);
        publishSnapshot();
        if (!SUPPRESSED_BASE_IDS.isEmpty()) {
            LOGGER.info("Compact Ores: {} ores are explicitly disabled/suppressed", SUPPRESSED_BASE_IDS.size());
        }
    }

    public static boolean isSuppressed(String baseBlockId) {
        if (baseBlockId == null) return false;
        // Runtime CompactOreState is the live source of truth; SUPPRESSED_BASE_IDS
        // mirrors the persisted list at startup and after an in-game save.
        return snapshot.suppressed.contains(baseBlockId) || CompactOreState.isDisabled(baseBlockId);
    }

    /** Runtime check: is this base block currently disabled? */
    public static boolean isBaseBlockDisabled(String baseBlockId) {
        return CompactOreState.isDisabled(baseBlockId);
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Phase 1 — Config-based registration (mod constructor)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Register all compact ores via DeferredRegister.
     * Called during mod construction with the merged list (config + cache + JAR scan).
     */
    public static synchronized void registerAll(List<CompactOre> ores) {
        // Register every configured ore, including currently disabled ones.
        // Forge cannot create registry entries after startup, so a disabled ore
        // must still own a block if it is to be re-enabled without a restart.
        List<CompactOre> enabled = new ArrayList<>(ores);
        allOres = new ArrayList<>(enabled);

        for (CompactOre ore : enabled) {
            String name = ore.getResourceName();

            if (REGISTERED_NAMES.contains(name)) {
                LOGGER.warn("Duplicate registration skipped: {}", name);
                continue;
            }
            REGISTERED_NAMES.add(name);

            RegistryObject<Block> block = BLOCKS.register(name,
                    () -> new CompactOreBlock(
                            BlockBehaviour.Properties.of()
                                    .mapColor(MapColor.STONE)
                                    .sound(SoundType.STONE)
                                    .strength(3.0F, 3.0F)
                                    .requiresCorrectToolForDrops(),
                            ore
                    ));

            RegistryObject<Item> item = ITEMS.register(name,
                    () -> new CompactOreBlockItem(block.get(), new Item.Properties(), ore));

            DEFERRED_BLOCKS.put(name, block);
            DEFERRED_ITEMS.put(name, item);
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(name, ore);
        }
        publishSnapshot();
        LOGGER.info("Compact Ores Port: Queued {} blocks/items from config (Phase 1)", ores.size());
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Phase 2 — Auto-discovery (RegisterEvent at LOW priority)
    //  Requires ordering="AFTER" dependencies in mods.toml for target mods
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Called via RegisterEvent at LOW priority — after our DeferredRegisters
     * AND after mods with ordering="AFTER" in our dependencies.
     * Scans ForgeRegistries.BLOCKS for ore-like blocks and registers
     * compact variants that weren't already covered by Phase 1.
     */
    public static void onRegisterEvent(RegisterEvent event) {
        // ── Register blocks ──
        event.register(Registries.BLOCK, helper -> {
            // Snapshot the entries to avoid ConcurrentModificationException —
            // helper.register() modifies the same registry we're iterating
            var snapshot = new ArrayList<>(ForgeRegistries.BLOCKS.getEntries());
            int count = 0;
            for (var entry : snapshot) {
                ResourceLocation blockId = entry.getKey().location();
                Block block = entry.getValue();

                if (block instanceof EntityBlock) continue;

                // Skip only our own blocks. Vanilla ores are also registered
                // here so adding them in the config screen later never needs a
                // game restart.
                if (CompactOres.MOD_ID.equals(blockId.getNamespace())) continue;

                String resourceName = "compactore__" + blockId.toString().replace(":", "__");

                // Already registered by Phase 1 (config/cache/JAR scan)
                if (REGISTERED_NAMES.contains(resourceName)) continue;

                // Disabled ores still need a block so they can be enabled at
                // runtime. Visibility and drops are controlled by CompactOreState.
                boolean vanillaOre = "minecraft".equals(blockId.getNamespace())
                        && (blockId.getPath().endsWith("_ore")
                        || "ancient_debris".equals(blockId.getPath()));
                if (!vanillaOre && !CompactOreRequirements.isOre(block, blockId)) continue;

                CompactOre placeholder = createPlaceholder(blockId);

                ResourceLocation rl = new ResourceLocation(CompactOres.MOD_ID, resourceName);
                CompactOreBlock compactBlock = new CompactOreBlock(
                        BlockBehaviour.Properties.of()
                                .mapColor(MapColor.STONE)
                                .sound(SoundType.STONE)
                                .strength(3.0F, 3.0F)
                                .requiresCorrectToolForDrops(),
                        placeholder);

                helper.register(rl, compactBlock);
                EXTRA_BLOCKS.put(resourceName, compactBlock);
                REGISTERED_NAMES.add(resourceName);
                PLACEHOLDER_ORES.put(resourceName, placeholder);
                ORE_BY_BASE_BLOCK.put(placeholder.getBaseBlockId(), placeholder);
                ORE_BY_RESOURCE_NAME.put(resourceName, placeholder);
                PHASE2_ORES.add(placeholder);
                count++;
            }
            publishSnapshot();
            if (count > 0) {
                LOGGER.info("Compact Ores Phase 2: Auto-discovered {} additional ore blocks", count);
                CompactOreBootLog.stage("Registry: " + count + " extra ore blocks");
            }
        });

        // ── Register items for auto-discovered blocks ──
        event.register(Registries.ITEM, helper -> {
            for (var e : EXTRA_BLOCKS.entrySet()) {
                String resourceName = e.getKey();
                Block block = e.getValue();
                CompactOre ore = PLACEHOLDER_ORES.get(resourceName);
                if (ore == null) continue;

                ResourceLocation rl = new ResourceLocation(CompactOres.MOD_ID, resourceName);
                CompactOreBlockItem item = new CompactOreBlockItem(block,
                        new Item.Properties(), ore);

                helper.register(rl, item);
                EXTRA_ITEMS.put(resourceName, item);
            }
        });
    }

    /** Get ores discovered during Phase 2 (for resource pack regeneration). */
    public static List<CompactOre> getPhase2Ores() {
        return PHASE2_ORES;
    }

    /** Create a placeholder CompactOre for an auto-discovered ore block. */
    private static CompactOre createPlaceholder(ResourceLocation blockId) {
        String fullId = blockId.toString();
        String resourceName = "compactore__" + fullId.replace(":", "__");
        String oreTexture = blockId.getNamespace() + ":block/" + blockId.getPath();
        String rockTexture = ModdedOreScanner.guessRockTexture(blockId);
        return new CompactOre(fullId, resourceName,
                3, 5, 0.10f,
                oreTexture, rockTexture,
                true, -3, true, false, false);
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Unified access API
    // ═══════════════════════════════════════════════════════════════════

    public static List<CompactOre> getAllOres() {
        return snapshot.allOres;
    }

    /**
     * Merge Phase 2 ores into the allOres list.
     * Called after Phase 2 completes, before resource pack generation.
     */
    public static synchronized void mergePhase2Ores() {
        if (PHASE2_ORES.isEmpty()) return;
        Set<String> knownBaseIds = new HashSet<>();
        for (CompactOre ore : allOres) knownBaseIds.add(ore.getBaseBlockId());
        for (CompactOre ore : PHASE2_ORES) {
            if (!knownBaseIds.contains(ore.getBaseBlockId())) {
                allOres.add(ore);
                knownBaseIds.add(ore.getBaseBlockId());
            }
        }
        publishSnapshot();
        LOGGER.info("Compact Ores: Merged {} Phase 2 ores (total: {})",
                PHASE2_ORES.size(), snapshot.allOres.size());
    }

    /**
     * Hot-reload: replace ore data for live config changes.
     */
    public static synchronized void updateOreData(List<CompactOre> newOres) {
        ORE_BY_BASE_BLOCK.clear();
        ORE_BY_RESOURCE_NAME.clear();
        List<CompactOre> active = new ArrayList<>();
        for (CompactOre ore : newOres) {
            if (!REGISTERED_NAMES.contains(ore.getResourceName())) {
                LOGGER.debug("Ore {} has no registered block (will need restart)", ore.getResourceName());
            }
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(ore.getResourceName(), ore);
            active.add(ore);
        }
        allOres = new ArrayList<>(active);
        publishSnapshot();
        LOGGER.info("Compact Ores Port: Updated ore data — {} total, {} registered",
                active.size(), REGISTERED_NAMES.size());
    }

    public static Block getBlockInstance(String resourceName) {
        RegistryObject<Block> ro = DEFERRED_BLOCKS.get(resourceName);
        if (ro != null && ro.isPresent()) return ro.get();
        return EXTRA_BLOCKS.get(resourceName);
    }

    public static Item getItemInstance(String resourceName) {
        RegistryObject<Item> ro = DEFERRED_ITEMS.get(resourceName);
        if (ro != null && ro.isPresent()) return ro.get();
        return EXTRA_ITEMS.get(resourceName);
    }

    public static Block getFirstBlock() {
        for (RegistryObject<Block> ro : DEFERRED_BLOCKS.values()) {
            if (ro.isPresent()) return ro.get();
        }
        for (Block b : EXTRA_BLOCKS.values()) return b;
        return null;
    }

    public static boolean hasBlock(String resourceName) {
        return REGISTERED_NAMES.contains(resourceName);
    }

    public static RegistryObject<Block> getBlock(String resourceName) {
        return DEFERRED_BLOCKS.get(resourceName);
    }

    public static RegistryObject<Item> getItem(String resourceName) {
        return DEFERRED_ITEMS.get(resourceName);
    }

    public static Map<String, RegistryObject<Block>> getAllBlocks() {
        return DEFERRED_BLOCKS;
    }

    public static CompactOre getOreByBaseBlock(String baseBlockId) {
        return snapshot.byBaseBlock.get(baseBlockId);
    }

    /**
     * Public runtime query: is the given base block currently an enabled,
     * registered compact ore (i.e. not disabled)?
     */
    public static boolean isOreEnabled(String baseBlockId) {
        return baseBlockId != null
                && snapshot.byBaseBlock.containsKey(baseBlockId)
                && !isSuppressed(baseBlockId);
    }

    public static CompactOre getOreByResourceName(String resourceName) {
        return snapshot.byResourceName.get(resourceName);
    }

    public static CompactOre getOreForBlock(Block block) {
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(block);
        if (blockId == null || !blockId.getNamespace().equals(CompactOres.MOD_ID)) return null;
        return getOreByResourceName(blockId.getPath());
    }
}
