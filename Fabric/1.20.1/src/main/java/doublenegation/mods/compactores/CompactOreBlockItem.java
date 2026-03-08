package doublenegation.mods.compactores;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Block item for compact ores.
 * Custom display name: "Compact {base ore name}"
 */
public class CompactOreBlockItem extends BlockItem {

    private final CompactOre oreData;

    public CompactOreBlockItem(Block block, Item.Properties props, CompactOre ore) {
        super(block, props);
        this.oreData = ore;
    }

    @Override
    public Component getName(ItemStack stack) {
        Block baseBlock = BuiltInRegistries.BLOCK.getOptional(
                new ResourceLocation(oreData.getBaseBlockId())).orElse(null);
        if (baseBlock != null) {
            Component baseName = baseBlock.asItem().getDefaultInstance().getHoverName();
            return Component.translatable("block.compactores.compact_ore", baseName);
        }
        return super.getName(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level,
                                List<Component> tooltip, TooltipFlag flag) {
        CompactOre live = CompactOreRegistry.getOreByResourceName(oreData.getResourceName());
        CompactOre ore = live != null ? live : oreData;

        tooltip.add(Component.translatable("item.compactores.tooltip.drops",
                        ore.getMinRolls(), ore.getMaxRolls())
                .withStyle(ChatFormatting.GOLD));

        int pct = Math.round(ore.getSpawnProbability() * 100);
        tooltip.add(Component.translatable("item.compactores.tooltip.spawn_chance", pct + "%")
                .withStyle(ChatFormatting.GREEN));

        tooltip.add(Component.translatable("item.compactores.tooltip.base_block",
                        ore.getBaseBlockId())
                .withStyle(ChatFormatting.DARK_GRAY));

        super.appendHoverText(stack, level, tooltip, flag);
    }

    @Override
    public boolean isEnabled(FeatureFlagSet features) {
        // Hide disabled ores from JEI/EMI/creative inventory
        return CompactOreRegistry.getOreByResourceName(oreData.getResourceName()) != null;
    }
}
