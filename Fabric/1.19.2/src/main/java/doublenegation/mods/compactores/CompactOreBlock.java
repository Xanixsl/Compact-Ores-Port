package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The compact ore block. Delegates many properties to the base ore block.
 */
public class CompactOreBlock extends Block {

    private final CompactOre initialOreData;
    private final String resourceName;
    private Block baseBlockCache = null;

    public CompactOreBlock(Properties props, CompactOre oreData) {
        super(props);
        this.initialOreData = oreData;
        this.resourceName = oreData.getResourceName();
    }

    public CompactOre getOreData() {
        CompactOre live = CompactOreRegistry.getOreByResourceName(resourceName);
        return live != null ? live : initialOreData;
    }

    public Block getBaseBlock() {
        if (baseBlockCache == null) {
            baseBlockCache = Registry.BLOCK.getOptional(
                    new ResourceLocation(getOreData().getBaseBlockId())).orElse(null);
        }
        return baseBlockCache;
    }

    @Override
    public float getExplosionResistance() {
        Block base = getBaseBlock();
        return base != null ? base.getExplosionResistance() : super.getExplosionResistance();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        Block base = getBaseBlock();
        if (base != null) {
            BlockState baseState = base.defaultBlockState();
            return baseState.getDestroyProgress(player, level, pos);
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootContext.Builder builder) {
        Block base = getBaseBlock();
        if (base == null) {
            return Collections.emptyList();
        }
        if (getOreData().isUseGetDrops()) {
            return getMultipliedDropsViaGetDrops(base, builder);
        }
        return Collections.emptyList();
    }

    private List<ItemStack> getMultipliedDropsViaGetDrops(Block base, LootContext.Builder builder) {
        BlockState baseState = base.defaultBlockState();
        List<ItemStack> baseDrops = baseState.getDrops(builder);
        int rolls = getRandomRolls();
        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            for (ItemStack drop : baseDrops) {
                result.add(drop.copy());
            }
        }
        return result;
    }

    /**
     * Spawn XP for compact ore — delegates to base block's spawnAfterBreak.
     * This replaces Forge's getExpDrop() which doesn't exist in vanilla/Fabric.
     */
    @Override
    public void spawnAfterBreak(BlockState state, ServerLevel level, BlockPos pos,
                                ItemStack tool, boolean dropExperience) {
        super.spawnAfterBreak(state, level, pos, tool, dropExperience);
        if (dropExperience) {
            Block base = getBaseBlock();
            if (base != null) {
                BlockState baseState = base.defaultBlockState();
                int rolls = getRandomRolls();
                for (int i = 0; i < rolls; i++) {
                    base.spawnAfterBreak(baseState, level, pos, tool, true);
                }
            }
        }
    }

    /**
     * Check if the player can harvest this compact ore.
     */
    public boolean canPlayerHarvest(Player player) {
        Block base = getBaseBlock();
        if (base != null) {
            BlockState baseState = base.defaultBlockState();
            return !baseState.requiresCorrectToolForDrops()
                    || player.hasCorrectToolForDrops(baseState);
        }
        return true;
    }

    public int getRandomRolls() {
        int min = getOreData().getMinRolls();
        int max = getOreData().getMaxRolls();
        if (min >= max) return min;
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
