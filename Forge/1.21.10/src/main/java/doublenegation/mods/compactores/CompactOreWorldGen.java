package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

/**
 * Handles world generation (retrogen) for compact ores.
 * On chunk load, scans for matching base ore blocks and replaces some with compact variants
 * based on spawn probability.
 *
 * Optimised: uses IdentityHashMap for O(1) block lookup, iterates through
 * chunk sections (skipping empty ones), and writes directly to the section
 * palette instead of calling level.setBlock() to avoid lighting / neighbor updates.
 */
public class CompactOreWorldGen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static List<CompactOre> ores = Collections.emptyList();

    /** Block instance → CompactOre  (identity equality – fast) */
    private static IdentityHashMap<Block, CompactOre> blockToOre;

    /** CompactOre resourceName → target BlockState */
    private static Map<String, BlockState> compactBlockStates;

    // Track generated chunks to avoid double-generation (simple in-memory set)
    private static final Set<Long> generatedChunks = Collections.synchronizedSet(new HashSet<>());

    public static void init(List<CompactOre> loadedOres) {
        ores = loadedOres;

        // Build fast lookup maps (Block instances are singletons in the registry)
        blockToOre = new IdentityHashMap<>();
        compactBlockStates = new HashMap<>();

        for (CompactOre ore : ores) {
            Block baseBlock = ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse(ore.getBaseBlockId()));
            if (baseBlock != null) {
                blockToOre.put(baseBlock, ore);
            }

            Block compactBlock = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (compactBlock != null) {
                compactBlockStates.put(ore.getResourceName(), compactBlock.defaultBlockState());
            }
        }

        // Clear generated chunks cache so retrogen re-runs with new settings.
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

        // Skip already generated chunks (simple in-memory tracking)
        if (!generatedChunks.add(key)) return;

        generate(serverLevel, chunk);
    }

    /**
     * Initial generation — runs on chunk load BEFORE the chunk is sent to clients.
     * Only converts base ores → compact ores (no reversal needed).
     */
    private void generate(ServerLevel level, LevelChunk chunk) {
        if (blockToOre == null || blockToOre.isEmpty() || compactBlockStates == null) return;

        Random random = new Random(getChunkSeed(level, chunk.getPos()));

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
            chunk.markUnsaved();
        }
    }

    /**
     * Re-generate a chunk that is already sent to clients.
     * 1. Revert ALL existing compact ores back to their base block
     * 2. Re-apply compact ore generation with current settings
     * Returns true if the chunk was modified.
     */
    private static boolean regenerateChunk(ServerLevel level, LevelChunk chunk) {
        if (compactBlockStates == null) return false;

        LevelChunkSection[] sections = chunk.getSections();
        boolean changed = false;

        // ── Phase 1: Revert all compact ores back to base blocks ──
        for (LevelChunkSection section : sections) {
            if (section == null || section.hasOnlyAir()) continue;

            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (state.getBlock() instanceof CompactOreBlock cob) {
                            Block baseBlock = cob.getBaseBlock();
                            if (baseBlock != null) {
                                section.setBlockState(x, y, z, baseBlock.defaultBlockState());
                                changed = true;
                            }
                        }
                    }
                }
            }
        }

        // ── Phase 2: Re-apply compact ore generation with current settings ──
        if (blockToOre != null && !blockToOre.isEmpty()) {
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
            chunk.markUnsaved();
        }
        return changed;
    }

    private long getChunkSeed(ServerLevel level, ChunkPos pos) {
        return getChunkSeedStatic(level, pos);
    }

    private static long getChunkSeedStatic(ServerLevel level, ChunkPos pos) {
        long worldSeed = level.getSeed();
        return worldSeed ^ ((long) pos.x * 341873128712L + (long) pos.z * 132897987541L);
    }

    /**
     * Re-process all currently loaded chunks around players.
     * Called after hot-reload so already-loaded chunks get the new compact ores
     * without requiring the player to leave and re-enter the area.
     *
     * MUST be called on the server thread (use server.execute()).
     *
     * Steps:
     * 1. Revert existing compact ores → base blocks
     * 2. Re-generate compact ores with new settings
     * 3. Send updated chunk data to all tracking clients
     */
    public static void reprocessLoadedChunks(MinecraftServer server) {
        if (server == null) return;

        int processed = 0;
        int synced = 0;
        for (ServerLevel level : server.getAllLevels()) {
            int viewDist = server.getPlayerList().getViewDistance();

            Set<Long> visited = new HashSet<>();
            List<ServerPlayer> players = new ArrayList<>(level.players());

            for (ServerPlayer player : players) {
                ChunkPos center = player.chunkPosition();
                for (int dx = -viewDist; dx <= viewDist; dx++) {
                    for (int dz = -viewDist; dz <= viewDist; dz++) {
                        int cx = center.x + dx;
                        int cz = center.z + dz;
                        long key = ChunkPos.asLong(cx, cz);
                        if (!visited.add(key)) continue;

                        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                        if (chunk == null) continue;

                        // Regenerate (revert + re-apply)
                        boolean changed = regenerateChunk(level, chunk);
                        processed++;

                        // Send updated chunk to all players tracking it
                        if (changed) {
                            ClientboundLevelChunkWithLightPacket packet =
                                    new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);
                            for (ServerPlayer p : players) {
                                if (isChunkInViewDistance(p, cx, cz, viewDist)) {
                                    p.connection.send(packet);
                                    synced++;
                                }
                            }
                        }
                    }
                }
            }
        }
        LOGGER.info("Compact Ores: Reprocessed {} loaded chunks, sent {} sync packets", processed, synced);
    }

    /** Check if a chunk is within a player's view distance. */
    private static boolean isChunkInViewDistance(ServerPlayer player, int cx, int cz, int viewDist) {
        ChunkPos pcp = player.chunkPosition();
        return Math.abs(cx - pcp.x) <= viewDist && Math.abs(cz - pcp.z) <= viewDist;
    }
}
