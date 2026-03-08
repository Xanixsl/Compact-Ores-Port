package doublenegation.mods.compactores;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.*;

/**
 * Handles world generation (retrogen) for compact ores.
 */
public class CompactOreWorldGen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static List<CompactOre> ores = Collections.emptyList();

    private static IdentityHashMap<Block, CompactOre> blockToOre;
    private static Map<String, BlockState> compactBlockStates;
    private static IdentityHashMap<Block, BlockState> compactToBase;

    private static final Set<Long> generatedChunks = Collections.synchronizedSet(new HashSet<>());

    public static void init(List<CompactOre> loadedOres) {
        ores = loadedOres;
        blockToOre = new IdentityHashMap<>();
        compactBlockStates = new HashMap<>();
        compactToBase = new IdentityHashMap<>();

        // Build compactToBase from ALL registered compact blocks (including disabled)
        // so that disabled ores can be reverted to base blocks during reprocess
        for (Map.Entry<String, Block> entry : CompactOreRegistry.getAllBlocks().entrySet()) {
            String resourceName = entry.getKey();
            Block compactBlock = entry.getValue();
            CompactOre ore = CompactOreRegistry.getOreByResourceName(resourceName);
            if (ore == null) {
                // Ore was removed from active list — use initial data from block
                if (compactBlock instanceof CompactOreBlock cob) {
                    ore = cob.getOreData();
                }
            }
            if (ore != null) {
                Block baseBlock = BuiltInRegistries.BLOCK.getOptional(
                        ResourceLocation.parse(ore.getBaseBlockId())).orElse(null);
                if (baseBlock != null) {
                    compactToBase.put(compactBlock, baseBlock.defaultBlockState());
                }
            }
        }

        // Build blockToOre and compactBlockStates from ACTIVE ores only
        for (CompactOre ore : ores) {
            Block baseBlock = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(ore.getBaseBlockId())).orElse(null);
            if (baseBlock != null) {
                blockToOre.put(baseBlock, ore);
            }

            Block compactBlock = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (compactBlock != null) {
                compactBlockStates.put(ore.getResourceName(), compactBlock.defaultBlockState());
            }
        }

        generatedChunks.clear();
        LOGGER.info("Compact Ores WorldGen initialized with {} active ore types ({} total revert mappings)",
                ores.size(), compactToBase.size());
    }

    public static void onChunkLoad(ServerLevel serverLevel, LevelChunk chunk) {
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
            chunk.markUnsaved();
        }
    }

    private static void regenerateChunk(ServerLevel level, LevelChunk chunk) {
        LevelChunkSection[] sections = chunk.getSections();
        boolean changed = false;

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
            chunk.markUnsaved();
        }
    }

    private static long getChunkSeedStatic(ServerLevel level, ChunkPos pos) {
        long worldSeed = level.getSeed();
        return worldSeed ^ ((long) pos.x * 341873128712L + (long) pos.z * 132897987541L);
    }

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
                        regenerateChunk(level, chunk);
                        processed++;
                        sendChunkToClients(level, chunk);
                    }
                }
            }
        }
        LOGGER.info("Compact Ores: Reprocessed {} loaded chunks", processed);
    }

    private static void sendChunkToClients(ServerLevel level, LevelChunk chunk) {
        ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(
                chunk, level.getLightEngine(), null, null);
        ChunkPos cp = chunk.getPos();
        for (ServerPlayer player : level.players()) {
            if (isChunkInViewDistance(player, cp)) {
                player.connection.send(packet);
            }
        }
    }

    private static boolean isChunkInViewDistance(ServerPlayer player, ChunkPos cp) {
        ChunkPos playerChunk = player.chunkPosition();
        int viewDist = player.level().getServer().getPlayerList().getViewDistance();
        return Math.abs(cp.x - playerChunk.x) <= viewDist
                && Math.abs(cp.z - playerChunk.z) <= viewDist;
    }
}
