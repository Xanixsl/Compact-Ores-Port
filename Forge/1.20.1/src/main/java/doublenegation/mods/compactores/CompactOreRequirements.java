package doublenegation.mods.compactores;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Public, non-hardcoded harvest/tool requirement API for compact ores.
 * <p>
 * The requirement for a base ore block is derived from its (Forge/vanilla)
 * {@link BlockState}:
 * <ul>
 *   <li>{@link BlockState#requiresCorrectToolForDrops()} decides whether a tool is needed.</li>
 *   <li>Forge tags ({@code forge:needs_wood_tool}, {@code forge:needs_gold_tool},
 *       {@code forge:needs_netherite_tool}) and vanilla tags
 *       ({@code minecraft:needs_stone_tool}, {@code minecraft:needs_iron_tool},
 *       {@code minecraft:needs_diamond_tool}) decide the tier.</li>
 *   <li>If a tool is required but no tag matches, a generic {@link Tier#WOOD}
 *       fallback is used.</li>
 * </ul>
 * Other mods may query a block's requirement, register a per-block override, a
 * global resolver predicate, or additional ore classifiers — all without any
 * compile-time dependency beyond the Forge API. Nothing here is hardcoded to a
 * fixed list of vanilla picks.
 */
public final class CompactOreRequirements {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Coarse harvest tier used to describe a base ore block. */
    public enum Tier {
        NONE, WOOD, GOLD, STONE, IRON, DIAMOND, NETHERITE, UNKNOWN
    }

    /** Immutable description of a base block's harvest requirement. */
    public record Requirement(boolean requiresCorrectTool, Tier tier, String source) {
        public Requirement(boolean requiresCorrectTool, Tier tier, String source) {
            this.requiresCorrectTool = requiresCorrectTool;
            this.tier = tier == null ? Tier.UNKNOWN : tier;
            this.source = source == null ? "unknown" : source;
        }

        public boolean isToolRequired() {
            return requiresCorrectTool;
        }
    }

    /** Resolver that may return an override for a base block, or {@code null} to fall through. */
    @FunctionalInterface
    public interface RequirementResolver {
        @Nullable
        Requirement resolve(@Nonnull Block baseBlock, @Nonnull BlockState baseState);
    }

    /** Extra ore classifier; return true to force a block to be treated as an ore. */
    @FunctionalInterface
    public interface OreClassifier {
        boolean isOre(@Nonnull Block block, @Nonnull ResourceLocation blockId);
    }

    private static final Map<String, RequirementResolver> OVERRIDES = new ConcurrentHashMap<>();
    private static final List<RequirementResolver> GLOBAL_RESOLVERS = new CopyOnWriteArrayList<>();
    private static final List<OreClassifier> CLASSIFIERS = new CopyOnWriteArrayList<>();

    private static final TagKey<Block> FORGE_ORES =
            TagKey.create(Registries.BLOCK, new ResourceLocation("forge", "ores"));

    private CompactOreRequirements() {}

    // ═══════════════════════════════════════════════════════════════════
    //  Requirement override registration
    // ═══════════════════════════════════════════════════════════════════

    /** Register a resolver override for a specific base block ID. */
    public static void registerRequirementOverride(@Nullable ResourceLocation baseBlockId,
                                                   @Nullable RequirementResolver resolver) {
        if (baseBlockId == null || resolver == null) return;
        OVERRIDES.put(baseBlockId.toString(), resolver);
        LOGGER.info("Compact Ores: registered requirement override for {}", baseBlockId);
    }

    /** Register a resolver override for a specific base block. */
    public static void registerRequirementOverride(@Nullable Block baseBlock,
                                                   @Nullable RequirementResolver resolver) {
        if (baseBlock == null || resolver == null) return;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(baseBlock);
        if (id != null) registerRequirementOverride(id, resolver);
    }

    /** Register a fixed requirement override for a specific base block ID. */
    public static void setRequirementOverride(@Nullable ResourceLocation baseBlockId,
                                              @Nullable Requirement requirement) {
        if (requirement == null) return;
        registerRequirementOverride(baseBlockId, (block, state) -> requirement);
    }

    /** Register a fixed requirement override for a specific base block ID. */
    public static void setRequirementOverride(@Nullable ResourceLocation baseBlockId,
                                              boolean requiresCorrectTool, @Nonnull Tier tier) {
        setRequirementOverride(baseBlockId, new Requirement(requiresCorrectTool, tier, "override"));
    }

    /** Remove a previously registered per-block override. */
    public static void clearRequirementOverride(@Nullable ResourceLocation baseBlockId) {
        if (baseBlockId != null) OVERRIDES.remove(baseBlockId.toString());
    }

    /**
     * Register a global resolver predicate consulted for any base block that has
     * no per-block override. Return {@code null} to fall through to tag-derived
     * defaults. Resolution order: per-block override → global resolvers → derived.
     */
    public static void registerGlobalResolver(@Nullable RequirementResolver resolver) {
        if (resolver != null) GLOBAL_RESOLVERS.add(resolver);
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Classification registration
    // ═══════════════════════════════════════════════════════════════════

    /** Register an additional ore classifier. */
    public static void registerClassifier(@Nullable OreClassifier classifier) {
        if (classifier != null) CLASSIFIERS.add(classifier);
    }

    /**
     * Register a name-space-scoped classifier. The predicate only runs for blocks
     * in {@code modId}; pass {@code null} to run for every namespace.
     */
    public static void registerClassifier(@Nullable String modId, @Nullable Predicate<Block> predicate) {
        if (predicate == null) return;
        CLASSIFIERS.add((block, blockId) ->
                (modId == null || modId.equals(blockId.getNamespace())) && predicate.test(block));
    }

    /**
     * Whether a block should be treated as an ore: registered classifiers first,
     * then the {@code forge:ores} tag, then the default name heuristic.
     */
    public static boolean isOre(@Nullable Block block, @Nullable ResourceLocation blockId) {
        if (block == null || blockId == null) return false;
        for (OreClassifier classifier : CLASSIFIERS) {
            try {
                if (classifier.isOre(block, blockId)) return true;
            } catch (Exception e) {
                LOGGER.warn("Compact Ores: ore classifier failed for {}: {}", blockId, e.getMessage());
            }
        }
        if (isInTag(block, FORGE_ORES)) return true;
        return ModdedOreScanner.isLikelyOreByName(blockId.getPath());
    }

    // ═══════════════════════════════════════════════════════════════════
    //  Requirement query
    // ═══════════════════════════════════════════════════════════════════

    /** Explicit per-block override, or {@code null} when none is registered. */
    @Nullable
    public static Requirement getOverride(@Nullable Block baseBlock) {
        if (baseBlock == null) return null;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(baseBlock);
        if (id == null) return null;
        RequirementResolver resolver = OVERRIDES.get(id.toString());
        if (resolver == null) return null;
        try {
            return resolver.resolve(baseBlock, baseBlock.defaultBlockState());
        } catch (Exception e) {
            LOGGER.warn("Compact Ores: requirement override for {} failed: {}", id, e.getMessage());
            return null;
        }
    }

    /** Explicit per-block override by base block ID, or {@code null}. */
    @Nullable
    public static Requirement getOverride(@Nullable String baseBlockId) {
        if (baseBlockId == null) return null;
        ResourceLocation id = ResourceLocation.tryParse(baseBlockId);
        Block block = id != null ? ForgeRegistries.BLOCKS.getValue(id) : null;
        return getOverride(block);
    }

    /** Resolve the requirement for a base block (override → global → derived). */
    @Nonnull
    public static Requirement getRequirement(@Nullable Block baseBlock) {
        if (baseBlock == null) return new Requirement(false, Tier.UNKNOWN, "fallback");
        return resolve(baseBlock.defaultBlockState(), ForgeRegistries.BLOCKS.getKey(baseBlock));
    }

    /** Resolve the requirement for a base block state (override → global → derived). */
    @Nonnull
    public static Requirement getRequirement(@Nullable BlockState baseState) {
        if (baseState == null) return new Requirement(false, Tier.UNKNOWN, "fallback");
        return resolve(baseState, ForgeRegistries.BLOCKS.getKey(baseState.getBlock()));
    }

    private static Requirement resolve(BlockState baseState, @Nullable ResourceLocation id) {
        if (id != null) {
            RequirementResolver resolver = OVERRIDES.get(id.toString());
            if (resolver != null) {
                try {
                    Requirement result = resolver.resolve(baseState.getBlock(), baseState);
                    if (result != null) return result;
                } catch (Exception e) {
                    LOGGER.warn("Compact Ores: requirement override for {} failed: {}", id, e.getMessage());
                }
            }
        }
        for (RequirementResolver resolver : GLOBAL_RESOLVERS) {
            try {
                Requirement result = resolver.resolve(baseState.getBlock(), baseState);
                if (result != null) return result;
            } catch (Exception e) {
                LOGGER.warn("Compact Ores: global requirement resolver failed: {}", e.getMessage());
            }
        }
        return derive(baseState);
    }

    /**
     * Derive a requirement purely from the base block state, using Forge/vanilla
     * tags with a generic fallback. Never hardcodes specific blocks.
     */
    @Nonnull
    public static Requirement derive(@Nonnull BlockState baseState) {
        boolean requiresTool;
        try {
            requiresTool = baseState.requiresCorrectToolForDrops();
        } catch (Exception e) {
            requiresTool = true;
        }
        if (!requiresTool) {
            return new Requirement(false, Tier.NONE, "vanilla:no-tool");
        }

        if (isInTag(baseState, Tags.Blocks.NEEDS_NETHERITE_TOOL))
            return new Requirement(true, Tier.NETHERITE, "forge:needs_netherite_tool");
        if (isInTag(baseState, BlockTags.NEEDS_DIAMOND_TOOL))
            return new Requirement(true, Tier.DIAMOND, "minecraft:needs_diamond_tool");
        if (isInTag(baseState, BlockTags.NEEDS_IRON_TOOL))
            return new Requirement(true, Tier.IRON, "minecraft:needs_iron_tool");
        if (isInTag(baseState, Tags.Blocks.NEEDS_GOLD_TOOL))
            return new Requirement(true, Tier.GOLD, "forge:needs_gold_tool");
        if (isInTag(baseState, BlockTags.NEEDS_STONE_TOOL))
            return new Requirement(true, Tier.STONE, "minecraft:needs_stone_tool");
        if (isInTag(baseState, Tags.Blocks.NEEDS_WOOD_TOOL))
            return new Requirement(true, Tier.WOOD, "forge:needs_wood_tool");

        // Requires a tool but no tag tells us the tier: lowest tool tier.
        return new Requirement(true, Tier.WOOD, "fallback:requires-tool");
    }

    private static boolean isInTag(BlockState state, TagKey<Block> tag) {
        try {
            return state.is(tag);
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isInTag(Block block, TagKey<Block> tag) {
        try {
            return block.defaultBlockState().is(tag);
        } catch (Exception e) {
            return false;
        }
    }
}
