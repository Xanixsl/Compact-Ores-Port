package doublenegation.mods.compactores;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Manages registration of compact ore blocks and items via direct Registry.register().
 */
public class CompactOreRegistry {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    private static final Map<String, Item> ITEMS = new LinkedHashMap<>();

    private static final Map<String, CompactOre> ORE_BY_BASE_BLOCK = new LinkedHashMap<>();
    private static final Map<String, CompactOre> ORE_BY_RESOURCE_NAME = new LinkedHashMap<>();

    private static final Set<String> REGISTERED_NAMES = new LinkedHashSet<>();
    private static final Set<String> REGISTERED_BASE_BLOCKS = new LinkedHashSet<>();

    private static List<CompactOre> allOres = Collections.emptyList();

    public static void registerAll(List<CompactOre> ores) {
        allOres = new ArrayList<>(ores);

        for (CompactOre ore : ores) {
            String name = ore.getResourceName();

            if (REGISTERED_NAMES.contains(name)) {
                LOGGER.warn("Duplicate registration skipped: {}", name);
                continue;
            }
            REGISTERED_NAMES.add(name);

            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(CompactOres.MOD_ID, name);
            Block block = Registry.register(BuiltInRegistries.BLOCK, rl,
                    new CompactOreBlock(
                            BlockBehaviour.Properties.of()
                                    .setId(ResourceKey.create(Registries.BLOCK, rl))
                                    .mapColor(MapColor.STONE)
                                    .sound(SoundType.STONE)
                                    .strength(3.0F, 3.0F)
                                    .requiresCorrectToolForDrops(),
                            ore
                    ));

            Item item = Registry.register(BuiltInRegistries.ITEM, rl,
                    new CompactOreBlockItem(block,
                            new Item.Properties().setId(ResourceKey.create(Registries.ITEM, rl)), ore));

            BLOCKS.put(name, block);
            ITEMS.put(name, item);
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(name, ore);
            REGISTERED_BASE_BLOCKS.add(ore.getBaseBlockId());
        }
        LOGGER.info("Compact Ores Port: Registered {} compact ore blocks/items", ores.size());
    }

    public static void preRegisterBlocks(List<CompactOre> ores) {
        int count = 0;
        for (CompactOre ore : ores) {
            String name = ore.getResourceName();
            if (REGISTERED_NAMES.contains(name)) continue;
            REGISTERED_NAMES.add(name);
            REGISTERED_BASE_BLOCKS.add(ore.getBaseBlockId());

            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(CompactOres.MOD_ID, name);
            Block block = Registry.register(BuiltInRegistries.BLOCK, rl,
                    new CompactOreBlock(
                            BlockBehaviour.Properties.of()
                                    .setId(ResourceKey.create(Registries.BLOCK, rl))
                                    .mapColor(MapColor.STONE)
                                    .sound(SoundType.STONE)
                                    .strength(3.0F, 3.0F)
                                    .requiresCorrectToolForDrops(),
                            ore
                    ));

            Item item = Registry.register(BuiltInRegistries.ITEM, rl,
                    new CompactOreBlockItem(block,
                            new Item.Properties().setId(ResourceKey.create(Registries.ITEM, rl)), ore));

            BLOCKS.put(name, block);
            ITEMS.put(name, item);
            count++;
        }
        if (count > 0) {
            LOGGER.info("Compact Ores Port: Pre-registered {} disabled ore blocks for hot-toggle", count);
        }
    }

    public static List<CompactOre> getAllOres() {
        return allOres;
    }

    public static void updateOreData(List<CompactOre> newOres) {
        List<CompactOre> applicable = new ArrayList<>();
        ORE_BY_BASE_BLOCK.clear();
        ORE_BY_RESOURCE_NAME.clear();
        for (CompactOre ore : newOres) {
            if (REGISTERED_NAMES.contains(ore.getResourceName())) {
                applicable.add(ore);
            } else {
                LOGGER.debug("Ore {} has no registered block (will need restart)", ore.getResourceName());
            }
            ORE_BY_BASE_BLOCK.put(ore.getBaseBlockId(), ore);
            ORE_BY_RESOURCE_NAME.put(ore.getResourceName(), ore);
        }
        allOres = newOres;
        LOGGER.info("Compact Ores Port: Updated ore data — {} total, {} registered",
                newOres.size(), applicable.size());
    }

    public static Block getBlockInstance(String resourceName) {
        return BLOCKS.get(resourceName);
    }

    public static Item getItemInstance(String resourceName) {
        return ITEMS.get(resourceName);
    }

    public static Block getFirstBlock() {
        for (Block block : BLOCKS.values()) {
            if (block != null) return block;
        }
        return null;
    }

    public static boolean hasBlock(String resourceName) {
        return REGISTERED_NAMES.contains(resourceName);
    }

    public static boolean isBaseBlockRegistered(String baseBlockId) {
        return REGISTERED_BASE_BLOCKS.contains(baseBlockId);
    }

    public static Map<String, Block> getAllBlocks() {
        return BLOCKS;
    }

    public static CompactOre getOreByBaseBlock(String baseBlockId) {
        return ORE_BY_BASE_BLOCK.get(baseBlockId);
    }

    public static CompactOre getOreByResourceName(String resourceName) {
        return ORE_BY_RESOURCE_NAME.get(resourceName);
    }

    public static CompactOre getOreForBlock(Block block) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(block);
        if (blockId == null || !blockId.getNamespace().equals(CompactOres.MOD_ID)) return null;
        return getOreByResourceName(blockId.getPath());
    }
}
