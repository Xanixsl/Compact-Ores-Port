package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Handles world generation (retrogen) for compact ores.
 * On chunk load, scans for matching base ore blocks and replaces some with compact variants.
 *
 * Two-phase regeneration for hot-reload:
 *   Phase 1: Revert ALL compact ore blocks → base blocks
 *   Phase 2: Re-apply compact ores with new settings
 */
public class CompactOreWorldGen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static List<CompactOre> ores = Collections.emptyList();

    /** Block instance → CompactOre  (identity equality – fast) */
    private static IdentityHashMap<Block, CompactOre> blockToOre;

    /** CompactOre resourceName → target BlockState */
    private static Map<String, BlockState> compactBlockStates;

    /** CompactOre block instance → base BlockState (for revert in Phase 1) */
    private static IdentityHashMap<Block, BlockState> compactToBase;

    // Track generated chunks to avoid double-generation (simple in-memory set)
    private static final Set<Long> generatedChunks = Collections.synchronizedSet(new HashSet<>());

    public static void init(List<CompactOre> loadedOres) {
        ores = loadedOres;

        blockToOre = new IdentityHashMap<>();
        compactBlockStates = new HashMap<>();
        compactToBase = new IdentityHashMap<>();

        for (CompactOre ore : ores) {
            Block baseBlock = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(ore.getBaseBlockId()));
            if (baseBlock != null) {
                blockToOre.put(baseBlock, ore);
            }

            Block compactBlock = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (compactBlock != null) {
                compactBlockStates.put(ore.getResourceName(), compactBlock.defaultBlockState());
                if (baseBlock != null) {
                    compactToBase.put(compactBlock, baseBlock.defaultBlockState());
                }
            }
        }

        generatedChunks.clear();
        LOGGER.info("Compact Ores WorldGen initialized with {} ore types", ores.size());
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;
        if (!(event.getChunk() instanceof LevelChunk chunk)) return;
        if (blockToOre == null || blockToOre.isEmpty()) return;

        ChunkPos cp = chunk.getPos();
        long key = cp.toLong();
        if (!generatedChunks.add(key)) return;

        generate(serverLevel, chunk);
    }

    private static void generate(ServerLevel level, LevelChunk chunk) {
        if (blockToOre == null || blockToOre.isEmpty() || compactBlockStates == null) return;

        Random random = new Random(getChunkSeedStatic(level, chunk.getPos()));

        LevelChunkSection[] sections = chunk.getSections();
        boolean changed = false;

        for (int sectionIdx = 0; sectionIdx < sections.length; sectionIdx++) {
            LevelChunkSection section = sections[sectionIdx];
            if (section == null || section.hasOnlyAir()) continue;

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        BlockState state = section.getBlockState(x, y, z);
                        CompactOre ore = blockToOre.get(state.getBlock());
                        if (ore == null) continue;

                        if (random.nextFloat() >= ore.getSpawnProbability()) continue;

                        BlockState compactState = compactBlockStates.get(ore.getResourceName());
                        if (compactState != null) {
                            section.setBlockState(x, y, z, compactState);
                            changed = true;
                        }
                    }
                }
            }
        }

        if (changed) {
            chunk.setUnsaved(true);
        }
    }

    /**
     * Regenerate a single chunk: Phase 1 (revert) + Phase 2 (re-apply).
     * Used by hot-reload so ores that were removed disappear, and new ones appear.
     */
    private static void regenerateChunk(ServerLevel level, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        boolean changed = false;

        // ── Phase 1: Revert ALL compact ore blocks → base ore blocks ──
        if (compactToBase != null && !compactToBase.isEmpty()) {
            for (LevelChunkSection section : sections) {
                if (section == null || section.hasOnlyAir()) continue;
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = 0; y < 16; y++) {
                            BlockState state = section.getBlockState(x, y, z);
                            BlockState baseState = compactToBase.get(state.getBlock());
                            if (baseState != null) {
                                section.setBlockState(x, y, z, baseState);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        // ── Phase 2: Re-apply compact ores with current settings ──
        if (blockToOre != null && !blockToOre.isEmpty() && compactBlockStates != null) {
            Random random = new Random(getChunkSeedStatic(level, chunk.getPos()));

            for (LevelChunkSection section : sections) {
                if (section == null || section.hasOnlyAir()) continue;
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        for (int y = 0; y < 16; y++) {
                            BlockState state = section.getBlockState(x, y, z);
                            CompactOre ore = blockToOre.get(state.getBlock());
                            if (ore == null) continue;

                            if (random.nextFloat() >= ore.getSpawnProbability()) continue;

                            BlockState compactState = compactBlockStates.get(ore.getResourceName());
                            if (compactState != null) {
                                section.setBlockState(x, y, z, compactState);
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        if (changed) {
            chunk.setUnsaved(true);
        }
    }

    private static long getChunkSeedStatic(ServerLevel level, ChunkPos pos) {
        long worldSeed = level.getSeed();
        return worldSeed ^ ((long) pos.x * 341873128712L + (long) pos.z * 132897987541L);
    }

    /**
     * Re-process all loaded chunks around players with Phase 1 revert + Phase 2 re-apply,
     * then send chunk packets to clients so changes are visible instantly.
     */
    public static void reprocessLoadedChunks(MinecraftServer server) {
        if (server == null) return;

        int processed = 0;
        for (ServerLevel level : server.getAllLevels()) {
            int viewDist = server.getPlayerList().getViewDistance();
            ServerChunkCache chunkSource = level.getChunkSource();

            Set<Long> visited = new HashSet<>();
            for (ServerPlayer player : level.players()) {
                ChunkPos center = player.chunkPosition();
                for (int dx = -viewDist; dx <= viewDist; dx++) {
                    for (int dz = -viewDist; dz <= viewDist; dz++) {
                        int cx = center.x + dx;
                        int cz = center.z + dz;
                        long key = ChunkPos.asLong(cx, cz);
                        if (!visited.add(key)) continue;

                        LevelChunk chunk = chunkSource.getChunkNow(cx, cz);
                        if (chunk == null) continue;

                        // Phase 1 + Phase 2
                        regenerateChunk(level, chunk);
                        processed++;

                        // Send updated chunk to all nearby players
                        sendChunkToClients(level, chunk);
                    }
                }
            }
        }
        LOGGER.info("Compact Ores: Reprocessed {} loaded chunks (revert + re-apply + sync)", processed);
    }

    /** Send a full chunk update packet to all players tracking this chunk. */
    private static void sendChunkToClients(ServerLevel level, LevelChunk chunk) {
        ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(
                chunk, level.getLightEngine(), null, null, true);

        ChunkPos cp = chunk.getPos();
        for (ServerPlayer player : level.players()) {
            if (isChunkInViewDistance(player, cp)) {
                player.connection.send(packet);
            }
        }
    }

    private static boolean isChunkInViewDistance(ServerPlayer player, ChunkPos cp) {
        ChunkPos playerChunk = player.chunkPosition();
        int viewDist = player.server.getPlayerList().getViewDistance();
        return Math.abs(cp.x - playerChunk.x) <= viewDist
                && Math.abs(cp.z - playerChunk.z) <= viewDist;
    }
}
