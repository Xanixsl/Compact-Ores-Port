package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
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
        return ForgeRegistries.BLOCKS.getValue(
                new ResourceLocation(getOreData().getBaseBlockId()));
    }

    /**
     * Whether this compact ore is currently disabled at runtime. Disabled ores
     * are never dropped, harvested, or yielded as output, but an already placed
     * block stays registered as an inert block.
     */
    public boolean isDisabled() {
        return CompactOreState.isDisabled(getOreData().getBaseBlockId());
    }

    /**
     * Explicit requirement override registered by another mod (if any). Only
     * used to relax the harvest requirement; the tag-derived base behaviour is
     * otherwise unchanged.
     */
    @Nullable
    private CompactOreRequirements.Requirement requirementOverride() {
        Block base = getBaseBlock();
        return base != null ? CompactOreRequirements.getOverride(base) : null;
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
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        // Disabled ores immediately stop dropping (silk, fortune, explosions and
        // automation alike). The block itself is left registered and placeable.
        if (isDisabled()) {
            return Collections.emptyList();
        }

        ItemStack tool = builder.getOptionalParameter(LootContextParams.TOOL);
        Player player = builder.getOptionalParameter(LootContextParams.THIS_ENTITY) instanceof Player p
                ? p : null;

        // Tool-tier check: a too-weak tool must not harvest drops from the
        // compact ore, matching the base ore's requirement. Only a non-empty
        // tool from the loot context is treated as a real break; explosions
        // always pass ItemStack.EMPTY (but may still carry a source entity),
        // so they and automation keep dropping like vanilla.
        boolean hasTool = tool != null && !tool.isEmpty();
        if (hasTool && player != null && !canPlayerHarvest(player) && !canToolHarvest(tool)) {
            return Collections.emptyList();
        }

        // Silk Touch yields exactly one compact-ore block, never the base ore's
        // multiplied loot.
        if (tool != null && EnchantmentHelper.hasSilkTouch(tool)) {
            return Collections.singletonList(new ItemStack(this));
        }

        Block base = getBaseBlock();
        if (base == null || base instanceof CompactOreBlock) {
            return Collections.emptyList();
        }
        return getMultipliedDropsViaGetDrops(base, builder);
    }

    private List<ItemStack> getMultipliedDropsViaGetDrops(Block base, LootParams.Builder builder) {
        BlockState baseState = base.defaultBlockState();

        // Re-run the base loot table for every roll so Fortune and drop
        // probability are rolled independently per roll. Fortune is capped
        // for compact ores only; vanilla ore drops remain unchanged.
        int rolls = getRandomRolls();
        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < rolls; i++) {
            result.addAll(getDropsWithCappedFortune(base, baseState, builder));
        }
        return result;
    }

    /**
     * Applies the same loot function as the base block, but limits the Fortune
     * level used by the loot table. This keeps high-level enchantment mods from
     * turning one compact ore into thousands of items while leaving vanilla
     * Fortune 0-5 behavior untouched.
     */
    private List<ItemStack> getDropsWithCappedFortune(Block base, BlockState baseState, LootParams.Builder builder) {
        ItemStack tool = builder.getOptionalParameter(LootContextParams.TOOL);
        int cap = CompactOres.getMaxFortuneLevel();
        if (tool == null || tool.isEmpty() || cap < 0) {
            return getSingleRollDrops(base, baseState, builder);
        }

        int fortune = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, tool);
        if (fortune <= cap) {
            return getSingleRollDrops(base, baseState, builder);
        }

        ItemStack cappedTool = tool.copy();
        Map<Enchantment, Integer> enchantments = new HashMap<>(EnchantmentHelper.getEnchantments(cappedTool));
        enchantments.put(Enchantments.BLOCK_FORTUNE, cap);
        EnchantmentHelper.setEnchantments(enchantments, cappedTool);

        builder.withParameter(LootContextParams.TOOL, cappedTool);
        try {
            return getSingleRollDrops(base, baseState, builder);
        } finally {
            builder.withParameter(LootContextParams.TOOL, tool);
        }
    }
    /* ── XP ───────────────────────────────────────────────────────────── */

    private List<ItemStack> getSingleRollDrops(Block base, BlockState baseState,
                                               LootParams.Builder builder) {
        if (getOreData().isUseGetDrops()) {
            return base.getDrops(baseState, builder);
        }

        ResourceLocation tableId = base.getLootTable();
        if (tableId == null || BuiltInLootTables.EMPTY.equals(tableId)) {
            return Collections.emptyList();
        }
        LootParams params = builder
                .withParameter(LootContextParams.BLOCK_STATE, baseState)
                .create(LootContextParamSets.BLOCK);
        ServerLevel level = params.getLevel();
        LootTable table = level.getServer().getLootData().getLootTable(tableId);
        return table.getRandomItems(params);
    }

    @Override
    public int getExpDrop(BlockState state, net.minecraft.world.level.LevelReader level,
                          net.minecraft.util.RandomSource random,
                          BlockPos pos, int fortuneLevel, int silkTouchLevel) {
        if (isDisabled()) {
            return 0;
        }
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
     * Delegate the vanilla/Forge harvest check to the base ore. This is the
     * hook ServerPlayerGameMode consults before calling playerDestroy, so a
     * tool that is too weak for the base ore produces no drops.
     */
    @Override
    public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
        if (isDisabled()) {
            return false;
        }
        CompactOreRequirements.Requirement override = requirementOverride();
        if (override != null && !override.requiresCorrectTool()) {
            return true;
        }
        Block base = getBaseBlock();
        if (base != null && !(base instanceof CompactOreBlock)) {
            return base.defaultBlockState().canHarvestBlock(level, pos, player);
        }
        return ForgeHooks.isCorrectToolForDrops(state, player);
    }

    /**
     * Check if the player can harvest this compact ore.
     * Delegates to the base ore block's harvest requirements.
     */
    public boolean canPlayerHarvest(Player player) {
        if (isDisabled()) {
            return false;
        }
        CompactOreRequirements.Requirement override = requirementOverride();
        if (override != null && !override.requiresCorrectTool()) {
            return true;
        }
        Block base = getBaseBlock();
        if (base != null) {
            BlockState baseState = base.defaultBlockState();
            return !baseState.requiresCorrectToolForDrops()
                    || ForgeHooks.isCorrectToolForDrops(baseState, player);
        }
        return true;
    }

    /**
     * Tool-only harvest check, used with the pre-break tool copy from the loot
     * context so a tool that broke on this hit still yields its drops.
     */
    public boolean canToolHarvest(ItemStack tool) {
        if (isDisabled()) {
            return false;
        }
        CompactOreRequirements.Requirement override = requirementOverride();
        if (override != null && !override.requiresCorrectTool()) {
            return true;
        }
        if (tool == null || tool.isEmpty()) {
            return false;
        }
        Block base = getBaseBlock();
        if (base != null) {
            BlockState baseState = base.defaultBlockState();
            return !baseState.requiresCorrectToolForDrops()
                    || tool.isCorrectToolForDrops(baseState);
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
