package doublenegation.mods.compactores;

import net.minecraft.ChatFormatting;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Block item for compact ores.
 * Custom display name: "Compact {base ore name}"
 * Tooltip shows drop multiplier, spawn chance, and base block info.
 */
public class CompactOreBlockItem extends BlockItem {

    private final CompactOre oreData;

    public CompactOreBlockItem(Block block, Item.Properties props, CompactOre ore) {
        super(block, props);
        this.oreData = ore;
    }

    @Override
    public Component getName(ItemStack stack) {
        Block baseBlock = ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation(oreData.getBaseBlockId()));
        if (baseBlock != null) {
            Component baseName = baseBlock.asItem().getDefaultInstance().getHoverName();
            return Component.translatable("block.compactores.compact_ore", baseName);
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        // Get live ore data (supports hot-reload)
        CompactOre live = CompactOreRegistry.getOreByResourceName(oreData.getResourceName());
        CompactOre ore = live != null ? live : oreData;

        // Line 1: Drop multiplier
        tooltip.add(Component.translatable("item.compactores.tooltip.drops",
                        ore.getMinRolls(), ore.getMaxRolls())
                .withStyle(ChatFormatting.GOLD));

        // Line 2: Spawn chance
        int pct = Math.round(ore.getSpawnProbability() * 100);
        tooltip.add(Component.translatable("item.compactores.tooltip.spawn_chance", pct + "%")
                .withStyle(ChatFormatting.GREEN));

        // Line 3: Base block ID (shown when advanced tooltips / shift)
        tooltip.add(Component.translatable("item.compactores.tooltip.base_block",
                        ore.getBaseBlockId())
                .withStyle(ChatFormatting.DARK_GRAY));

        super.appendHoverText(stack, level, tooltip, flag);
    }
}
