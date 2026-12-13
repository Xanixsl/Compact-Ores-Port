package doublenegation.mods.compactores.compat.jade;

import doublenegation.mods.compactores.CompactOre;
import doublenegation.mods.compactores.CompactOreBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.tags.ITag;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

import java.util.List;

/**
 * Jade block component provider for compact ores.
 * <p>
 * Appends the real roll range from {@link CompactOre} and a harvest requirement derived
 * from the base ore block's tags / harvest predicates. Tool names are resolved from actual
 * registered tool items (never hardcoded vanilla names), with a generic fallback when no
 * concrete tool can be determined.
 */
public final class CompactOreJadeProvider implements IBlockComponentProvider {

    public static final CompactOreJadeProvider INSTANCE = new CompactOreJadeProvider();

    private static final ResourceLocation UID =
            new ResourceLocation("compactores", "compact_ore_info");

    private static final List<TagKey<Item>> TOOL_TAGS = List.of(
            ItemTags.PICKAXES, ItemTags.AXES, ItemTags.SHOVELS, ItemTags.HOES);

    private CompactOreJadeProvider() {
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (!(accessor.getBlock() instanceof CompactOreBlock compact)) {
            return;
        }
        if (compact.isDisabled()) {
            return;
        }

        CompactOre ore = compact.getOreData();
        if (ore != null) {
            tooltip.add(Component.translatable(
                    "item.compactores.tooltip.drops", ore.getMinRolls(), ore.getMaxRolls()));
        }

        Block baseBlock = compact.getBaseBlock();
        BlockState requirementState = baseBlock != null && !(baseBlock instanceof CompactOreBlock)
                ? baseBlock.defaultBlockState()
                : accessor.getBlockState();

        tooltip.add(harvestLine(requirementState));
    }

    private static Component harvestLine(BlockState state) {
        if (!state.requiresCorrectToolForDrops()) {
            return Component.literal("Harvest: any tool");
        }

        int requiredTier = 0;
        if (state.is(BlockTags.NEEDS_DIAMOND_TOOL)) {
            requiredTier = 3;
        } else if (state.is(BlockTags.NEEDS_IRON_TOOL)) {
            requiredTier = 2;
        } else if (state.is(BlockTags.NEEDS_STONE_TOOL)) {
            requiredTier = 1;
        }

        ItemStack tool = findTool(primaryToolTag(state), requiredTier, state);
        if (tool != null) {
            return Component.literal("Harvest: ").append(tool.getHoverName());
        }
        return Component.literal("Harvest: correct tool required");
    }

    private static TagKey<Item> primaryToolTag(BlockState state) {
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) {
            return ItemTags.PICKAXES;
        }
        if (state.is(BlockTags.MINEABLE_WITH_AXE)) {
            return ItemTags.AXES;
        }
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) {
            return ItemTags.SHOVELS;
        }
        if (state.is(BlockTags.MINEABLE_WITH_HOE)) {
            return ItemTags.HOES;
        }
        return null;
    }

    private static ItemStack findTool(TagKey<Item> primary, int requiredTier, BlockState state) {
        ItemStack found = searchTag(primary, requiredTier, state);
        if (found != null) {
            return found;
        }
        for (TagKey<Item> tag : TOOL_TAGS) {
            if (tag.equals(primary)) {
                continue;
            }
            found = searchTag(tag, requiredTier, state);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static ItemStack searchTag(TagKey<Item> tag, int requiredTier, BlockState state) {
        if (tag == null) {
            return null;
        }
        var tagManager = ForgeRegistries.ITEMS.tags();
        if (tagManager == null) {
            return null;
        }
        ITag<Item> contents = tagManager.getTag(tag);
        if (contents == null) {
            return null;
        }

        ItemStack best = null;
        int bestTier = Integer.MAX_VALUE;
        for (Item item : contents) {
            ItemStack stack = new ItemStack(item);
            if (stack.isEmpty() || !stack.isCorrectToolForDrops(state)) {
                continue;
            }
            int tier = item instanceof TieredItem tiered ? tiered.getTier().getLevel() : 0;
            if (tier < requiredTier) {
                continue;
            }
            if (tier < bestTier) {
                bestTier = tier;
                best = stack;
                if (tier == requiredTier) {
                    break;
                }
            }
        }
        return best;
    }
}
