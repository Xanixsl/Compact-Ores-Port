package doublenegation.mods.compactores;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.material.MaterialColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Manages registration of compact ore blocks and items via DeferredRegister.
 * <p>
 * All ores are registered during mod construction from two sources:
 * 1. TOML config files (user-editable)
 * 2. Auto-discovery cache (_auto_discovered.json from previous game launch scan)
 * <p>
 * The old "Phase 2" (RegisterEvent at LOW priority) was removed because Forge
 * dispatches RegisterEvent per-mod in loading order — blocks from mods loading
 * after "compactores" were invisible to the scanner.
 */
public class CompactOreRegistry {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, CompactOres.MOD_ID);
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, CompactOres.MOD_ID);

    // Registered block/item references
    private static final Map<String, RegistryObject<Block>> DEFERRED_BLOCKS = new LinkedHashMap<>();
    private static final Map<String, RegistryObject<Item>> DEFERRED_ITEMS = new LinkedHashMap<>();

    // Ore data maps (updated on hot-reload)
    private static final Map<String, CompactOre> ORE_BY_BASE_BLOCK = new LinkedHashMap<>();
    private static final Map<String, CompactOre> ORE_BY_RESOURCE_NAME = new LinkedHashMap<>();

    private static final Set<String> REGISTERED_NAMES = new LinkedHashSet<>();
    private static final Set<String> REGISTERED_BASE_BLOCKS = new LinkedHashSet<>();

    private static List<CompactOre> allOres = Collections.emptyList();

    // ═══════════════════════════════════════════════════════════════════
    //  Registration (called once from mod constructor)
    // ═══════════════════════════════════════════════════════════════════

    /**
     * Register all compact ores via DeferredRegister.
     * Called during mod construction with the merged list (config + auto-discovered).
     */
    public static void registerAll(List<CompactOre> ores) {
        allOres = new ArrayList<>(ores);

        for (CompactOre ore : ores) {
            String name = ore.getResourceName();

            if (REGISTERED_NAMES.contains(name)) {
                LOGGER.warn("Duplicate registration skipped: {}", name);
                continue;
            }
            REGISTERED_NAMES.add(name);

            RegistryObject<Block> block = BLOCKS.register(name,
                    () -> new CompactOreBlock(
                            BlockBehaviour.Properties.of(Material.STONE, MaterialColor.STONE)
                                    .sound(SoundType.STONE)
                                    .strength(3.0F, 3.0F)
                                    .requiresCorrectToolForDrops(),
                            ore
                    ));

            RegistryObject<Item> item = ITEMS.register(name,
                    () -> new CompactOreBlockItem(block.get(),
                            new Item.Properties().tab(CompactOres.COMPACT_ORES_TAB), ore));

            DEFERRED_BLOCKS.put(name, block);
            DEFERRED_ITEMS.put(name, item);
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(name, ore);
            REGISTERED_BASE_BLOCKS.add(ore.getBaseBlockId());
        }
        LOGGER.info("Compact Ores Port: Registered {} compact ore blocks/items", ores.size());
    }

    /**
     * Pre-register blocks for disabled ores so hot-toggle works without restart.
     * Only creates Block/Item via DeferredRegister, does NOT add to allOres or active data maps.
     */
    public static void preRegisterBlocks(List<CompactOre> ores) {
        int count = 0;
        for (CompactOre ore : ores) {
            String name = ore.getResourceName();
            if (REGISTERED_NAMES.contains(name)) continue;
            REGISTERED_NAMES.add(name);
            REGISTERED_BASE_BLOCKS.add(ore.getBaseBlockId());

            RegistryObject<Block> block = BLOCKS.register(name,
                    () -> new CompactOreBlock(
                            BlockBehaviour.Properties.of(Material.STONE, MaterialColor.STONE)
                                    .sound(SoundType.STONE)
                                    .strength(3.0F, 3.0F)
                                    .requiresCorrectToolForDrops(),
                            ore
                    ));

            RegistryObject<Item> item = ITEMS.register(name,
                    () -> new CompactOreBlockItem(block.get(),
                            new Item.Properties().tab(CompactOres.COMPACT_ORES_TAB), ore));

            DEFERRED_BLOCKS.put(name, block);
            DEFERRED_ITEMS.put(name, item);
            count++;
        }
        if (count > 0) {
            LOGGER.info("Compact Ores Port: Pre-registered {} disabled ore blocks for hot-toggle", count);
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Unified access API
    // ═══════════════════════════════════════════════════════════════════

    public static List<CompactOre> getAllOres() {
        return allOres;
    }

    /**
     * Hot-reload: replace ore data for live config changes.
     * Only updates ores that have a registered block (registry is frozen).
     */
    public static void updateOreData(List<CompactOre> newOres) {
        List<CompactOre> applicable = new ArrayList<>();
        ORE_BY_BASE_BLOCK.clear();
        ORE_BY_RESOURCE_NAME.clear();
        for (CompactOre ore : newOres) {
            if (REGISTERED_NAMES.contains(ore.getResourceName())) {
                applicable.add(ore);
            } else {
                // Keep unregistered ores in maps for data lookups, just can't place in world
                LOGGER.debug("Ore {} has no registered block (will need restart)", ore.getResourceName());
            }
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(ore.getResourceName(), ore);
        }
        allOres = newOres; // keep full list for creative tab display etc.
        LOGGER.info("Compact Ores Port: Updated ore data — {} total, {} registered",
                newOres.size(), applicable.size());
    }

    public static Block getBlockInstance(String resourceName) {
        RegistryObject<Block> ro = DEFERRED_BLOCKS.get(resourceName);
        if (ro != null && ro.isPresent()) return ro.get();
        return null;
    }

    public static Item getItemInstance(String resourceName) {
        RegistryObject<Item> ro = DEFERRED_ITEMS.get(resourceName);
        if (ro != null && ro.isPresent()) return ro.get();
        return null;
    }

    public static Block getFirstBlock() {
        for (RegistryObject<Block> ro : DEFERRED_BLOCKS.values()) {
            if (ro.isPresent()) return ro.get();
        }
        return null;
    }

    public static boolean hasBlock(String resourceName) {
        return REGISTERED_NAMES.contains(resourceName);
    }

    public static boolean isBaseBlockRegistered(String baseBlockId) {
        return REGISTERED_BASE_BLOCKS.contains(baseBlockId);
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
        return ORE_BY_BASE_BLOCK.get(baseBlockId);
    }

    public static CompactOre getOreByResourceName(String resourceName) {
        return ORE_BY_RESOURCE_NAME.get(resourceName);
    }

    public static CompactOre getOreForBlock(Block block) {
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(block);
        if (blockId == null || !blockId.getNamespace().equals(CompactOres.MOD_ID)) return null;
        return getOreByResourceName(blockId.getPath());
    }
}
