package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Converts vanilla/modded ore blocks into compact ore blocks.
 *
 * New chunks use the normal ore table. Existing chunks are touched only by
 * ores explicitly marked {@code retrogen=true}. A persistent per-level index
 * makes this safe across restarts and dimensions.
 *
 * This class never scans for CompactOreBlock and never reverses compact blocks:
 * that would destroy blocks placed by players.
 */
public class CompactOreWorldGen {

    private static final Logger LOGGER = LogManager.getLogger();

    private static volatile List<CompactOre> ores = Collections.emptyList();

    /** Base block -> ore data for normal generation (new chunks). */
    private static volatile IdentityHashMap<Block, CompactOre> blockToOre =
            new IdentityHashMap<>();

    /** Base block -> ore data for retrogen (existing chunks only). */
    private static volatile IdentityHashMap<Block, CompactOre> retrogenBlockToOre =
            new IdentityHashMap<>();

    /** CompactOre resourceName -> target BlockState. */
    private static volatile Map<String, BlockState> compactBlockStates =
            Collections.emptyMap();

    /** Per-ore generation fingerprints for targeted retrogen invalidation. */
    private static volatile Map<String, String> oreFingerprints = Collections.emptyMap();

    public static void init(List<CompactOre> loadedOres) {
        List<CompactOre> copy = loadedOres == null
                ? Collections.emptyList()
                : new ArrayList<>(loadedOres);
        ores = copy;

        IdentityHashMap<Block, CompactOre> all = new IdentityHashMap<>();
        IdentityHashMap<Block, CompactOre> retrogen = new IdentityHashMap<>();
        Map<String, BlockState> states = new HashMap<>();

        for (CompactOre ore : copy) {
            if (ore == null || CompactOreState.isDisabled(ore.getBaseBlockId())) continue;

            Block baseBlock = ForgeRegistries.BLOCKS.getValue(
                    new ResourceLocation(ore.getBaseBlockId()));
            if (baseBlock != null) {
                all.put(baseBlock, ore);
                if (ore.isRetrogen()) retrogen.put(baseBlock, ore);
            }

            Block compactBlock = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (compactBlock != null) {
                states.put(ore.getResourceName(), compactBlock.defaultBlockState());
            }
        }

        blockToOre = all;
        retrogenBlockToOre = retrogen;
        compactBlockStates = states;

        List<CompactOre> sorted = new ArrayList<>(copy);
        sorted.sort(java.util.Comparator.comparing(CompactOre::getBaseBlockId));
        Map<String, String> fps = new LinkedHashMap<>();
        for (CompactOre ore : sorted) {
            if (ore == null) continue;
            String fp = ore.getBaseBlockId() + "|"
                    + ore.getMinRolls() + "|"
                    + ore.getMaxRolls() + "|"
                    + ore.getSpawnProbability() + "|"
                    + ore.isRetrogen() + "|"
                    + CompactOreState.isDisabled(ore.getBaseBlockId());
            fps.put(ore.getResourceName(), fp);
        }
        oreFingerprints = Collections.unmodifiableMap(fps);

        LOGGER.info("Compact Ores WorldGen initialized: {} normal, {} retrogen ore types",
                all.size(), retrogen.size());
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;

        IdentityHashMap<Block, CompactOre> normal = blockToOre;
        IdentityHashMap<Block, CompactOre> retrogen = retrogenBlockToOre;
        Map<String, BlockState> states = compactBlockStates;
        Map<String, String> fingerprints = oreFingerprints;
        if (normal == null || normal.isEmpty()) return;

        ChunkPos pos = chunk.getPos();
        CompactOreSavedData index = CompactOreSavedData.get(level);
        String dimensionId = level.dimension().location().toString();
        boolean marked = index.contains(dimensionId, pos);
        boolean newChunk = event.isNewChunk();

        // Migration from the old global-index format: keep old chunks as
        // processed and adopt the current per-ore baseline. Do not mass-retrogen
        // every old world on upgrade.
        if (marked && index.oreFingerprintCount() == 0) {
            index.baselineOreFingerprints(fingerprints);
            index.setOreFingerprintVersion(2);
            return;
        }

        // Old per-ore values (before lateGeneration was removed) must not look
        // like a config change for every ore. Adopt the current baseline after
        // an upgrade; only unmarked chunks are eligible for retrogen.
        if (marked && index.getOreFingerprintVersion() == 0
                && index.oreFingerprintCount() > 0) {
            index.setAllOreFingerprints(fingerprints);
            index.setOreFingerprintVersion(2);
            return;
        }

        if (newChunk) {
            try {
                generate(level, chunk, normal, states);
                index.mark(dimensionId, pos);
                index.setAllOreFingerprints(fingerprints);
                index.setOreFingerprintVersion(2);
            } catch (Exception e) {
                LOGGER.error("Compact Ores: chunk generation failed at {} in {}",
                        pos, level.dimension().location(), e);
            }
            return;
        }

        Set<String> pending = new HashSet<>();
        if (retrogen != null) {
            for (CompactOre ore : retrogen.values()) {
                String current = fingerprints.get(ore.getResourceName());
                if (!marked || !Objects.equals(current,
                        index.oreFingerprint(ore.getResourceName()))) {
                    pending.add(ore.getResourceName());
                }
            }
        }

        if (pending.isEmpty()) {
            if (!marked) {
                index.mark(dimensionId, pos);
                index.setAllOreFingerprints(fingerprints);
                index.setOreFingerprintVersion(2);
            }
            return;
        }

        IdentityHashMap<Block, CompactOre> filtered = new IdentityHashMap<>();
        for (Map.Entry<Block, CompactOre> entry : retrogen.entrySet()) {
            if (pending.contains(entry.getValue().getResourceName())) {
                filtered.put(entry.getKey(), entry.getValue());
            }
        }

        try {
            generate(level, chunk, filtered, states);
            // Mark only after the complete pass succeeded. If an exception
            // escapes, the chunk remains pending for the next load.
            if (!marked) index.mark(dimensionId, pos);
            index.setAllOreFingerprints(fingerprints);
            index.setOreFingerprintVersion(2);
        } catch (Exception e) {
            LOGGER.error("Compact Ores: chunk generation failed at {} in {}",
                    pos, level.dimension().location(), e);
        }
    }

    private static void generate(ServerLevel level, LevelChunk chunk,
                                 IdentityHashMap<Block, CompactOre> table,
                                 Map<String, BlockState> compactStates) {
        if (table == null || table.isEmpty() || compactStates == null) return;

        Random random = new Random(getChunkSeed(level, chunk.getPos()));
        LevelChunkSection[] sections = chunk.getSections();
        boolean changed = false;

        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) continue;

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        BlockState state = section.getBlockState(x, y, z);
                        CompactOre ore = table.get(state.getBlock());
                        if (ore == null) continue;
                        if (random.nextFloat() >= ore.getSpawnProbability()) continue;

                        BlockState compactState = compactStates.get(ore.getResourceName());
                        if (compactState != null) {
                            section.setBlockState(x, y, z, compactState);
                            changed = true;
                        }
                    }
                }
            }
        }

        if (changed) chunk.setUnsaved(true);
    }

    private static long getChunkSeed(ServerLevel level, ChunkPos pos) {
        long worldSeed = level.getSeed();
        return worldSeed ^ ((long) pos.x * 341873128712L + (long) pos.z * 132897987541L);
    }
}
