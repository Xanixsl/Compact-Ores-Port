package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The compact ore block. Delegates many properties to the base ore block.
 * When broken, drops multiple times the base ore's drops (minRolls - maxRolls).
 *
 * Ore data is looked up dynamically from the registry so that hot-reload
 * changes (rolls, probability, etc.) take effect without a game restart.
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

    /**
     * Get ore data — dynamically resolved so hot-reload changes apply immediately.
     */
    public CompactOre getOreData() {
        CompactOre live = CompactOreRegistry.getOreByResourceName(resourceName);
        return live != null ? live : initialOreData;
    }

    /**
     * Get the base ore block, lazily resolved from the registry.
     */
    public Block getBaseBlock() {
        if (baseBlockCache == null) {
            baseBlockCache = ForgeRegistries.BLOCKS.getValue(
                    new ResourceLocation(getOreData().getBaseBlockId()));
        }
        return baseBlockCache;
    }

    /* ── Delegate properties to base ore ──────────────────────────────── */

    @Override
    public float getExplosionResistance() {
        Block base = getBaseBlock();
        return base != null ? base.getExplosionResistance() : super.getExplosionResistance();
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        Block base = getBaseBlock();
        if (base != null) {
            // Delegate destroy speed check to the base ore block
            BlockState baseState = base.defaultBlockState();
            return baseState.getDestroyProgress(player, level, pos);
        }
        return super.getDestroyProgress(state, player, level, pos);
    }

    /* ── Drops ────────────────────────────────────────────────────────── */

    @Override
    public List<ItemStack> getDrops(BlockState state, LootContext.Builder builder) {
        Block base = getBaseBlock();
        if (base == null) {
            return Collections.emptyList();
        }

        if (getOreData().isUseGetDrops()) {
            // Use Block.getDrops method for compatible ores
            return getMultipliedDropsViaGetDrops(base, builder);
        }

        // Default: return empty here, drops are handled in the break event
        // (see CompactOres.onBlockBroken)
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

    /* ── XP ───────────────────────────────────────────────────────────── */

    @Override
    public int getExpDrop(BlockState state, net.minecraft.world.level.LevelReader level,
                          net.minecraft.util.RandomSource random,
                          BlockPos pos, int fortuneLevel, int silkTouchLevel) {
        Block base = getBaseBlock();
        if (base != null && silkTouchLevel == 0) {
            int baseXp = base.getExpDrop(base.defaultBlockState(), level, random, pos, fortuneLevel, silkTouchLevel);
            int rolls = getRandomRolls();
            return baseXp * rolls;
        }
        return 0;
    }

    /* ── Tool requirement delegation ──────────────────────────────────── */

    /**
     * Check if the player can harvest this compact ore.
     * Delegates to the base ore block's harvest requirements.
     */
    public boolean canPlayerHarvest(Player player) {
        Block base = getBaseBlock();
        if (base != null) {
            BlockState baseState = base.defaultBlockState();
            return !baseState.requiresCorrectToolForDrops()
                    || ForgeHooks.isCorrectToolForDrops(baseState, player);
        }
        return true;
    }

    /* ── Helper ───────────────────────────────────────────────────────── */

    public int getRandomRolls() {
        int min = getOreData().getMinRolls();
        int max = getOreData().getMaxRolls();
        if (min >= max) return min;
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }
}
