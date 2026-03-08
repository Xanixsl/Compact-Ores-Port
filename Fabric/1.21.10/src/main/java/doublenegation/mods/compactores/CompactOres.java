package doublenegation.mods.compactores;

import com.mojang.brigadier.CommandDispatcher;
import doublenegation.mods.compactores.config.ConfigLoader;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.*;

/**
 * Compact Ores Port — Fabric 1.21.1 entry point.
 */
public class CompactOres implements ModInitializer {

    public static final String MOD_ID = "compactores";
    private static final Logger LOGGER = LogManager.getLogger();

    // ── Debug tracking ──────────────────────────────────────────────
    private static int configOreCount = 0;
    private static int cacheOreCount = 0;
    private static int cacheMergedCount = 0;
    private static int jarScanCount = 0;
    private static int jarMergedCount = 0;
    private static int totalRegistered = 0;
    private static int scanFoundCount = 0;
    private static int needRestartCount = 0;
    private static List<String> needRestartNames = new ArrayList<>();
    private static String lastError = null;

    private static List<CompactOre> compactOres;
    private static Path resourcePackPath;
    private static MinecraftServer currentServer;
    private static boolean commonSetupDone = false;

    public static volatile boolean needsCreativeTabRebuild = false;

    // Creative tab (Fabric API 1.21.1)
    public static CreativeModeTab COMPACT_ORES_TAB;

    @Override
    public void onInitialize() {
        LOGGER.info("Compact Ores Port (Fabric 1.21.10) initializing...");

        // ─── Step 1: Load ores from TOML configs ───────────────────────
        compactOres = ConfigLoader.loadOres();
        configOreCount = compactOres.size();
        LOGGER.info("Step 1: Loaded {} ores from TOML configs", configOreCount);
        for (CompactOre ore : compactOres) {
            LOGGER.info("  CONFIG: {} → {}", ore.getBaseBlockId(), ore.getResourceName());
        }

        // ─── Load disabled ores list ────────────────────────────────
        Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();
        List<CompactOre> disabledForRegistration = new ArrayList<>();

        // ─── Load global settings for auto-discovered ores ──────────
        Map<String, Object> globalSettings = ConfigLoader.loadGlobalSettings();

        // ─── Step 2: Merge auto-discovered ores from previous scan ─────
        List<AutoDiscoveryCache.OreEntry> discovered = AutoDiscoveryCache.load();
        cacheOreCount = discovered.size();
        if (!discovered.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
            for (AutoDiscoveryCache.OreEntry entry : discovered) {
                if (disabledOres.contains(entry.blockId)) {
                    if (!knownBaseIds.contains(entry.blockId)) {
                        disabledForRegistration.add(AutoDiscoveryCache.toCompactOre(entry, globalSettings));
                        knownBaseIds.add(entry.blockId);
                    }
                    LOGGER.info("  CACHE SKIP: {} (disabled, pre-registering block)", entry.blockId);
                    continue;
                }
                if (!knownBaseIds.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry, globalSettings));
                    knownBaseIds.add(entry.blockId);
                    cacheMergedCount++;
                    LOGGER.info("  CACHE+: {} (merged from auto-discovery)", entry.blockId);
                }
            }
            LOGGER.info("Step 2: Cache had {} entries, merged {} new ores (total: {})",
                    cacheOreCount, cacheMergedCount, compactOres.size());
        } else {
            LOGGER.info("Step 2: No auto-discovery cache found (first run?)");
        }

        // ─── Step 2.5: Pre-scan mod JARs for ore blockstates ────────────
        List<AutoDiscoveryCache.OreEntry> jarOres = ModdedOreScanner.scanModJars();
        jarScanCount = jarOres.size();
        if (!jarOres.isEmpty()) {
            Set<String> knownBaseIds2 = new HashSet<>();
            for (CompactOre ore : compactOres) knownBaseIds2.add(ore.getBaseBlockId());
            for (AutoDiscoveryCache.OreEntry entry : jarOres) {
                if (disabledOres.contains(entry.blockId)) {
                    if (!knownBaseIds2.contains(entry.blockId)) {
                        disabledForRegistration.add(AutoDiscoveryCache.toCompactOre(entry, globalSettings));
                        knownBaseIds2.add(entry.blockId);
                    }
                    LOGGER.info("  JAR SKIP: {} (disabled, pre-registering block)", entry.blockId);
                    continue;
                }
                if (!knownBaseIds2.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry, globalSettings));
                    knownBaseIds2.add(entry.blockId);
                    jarMergedCount++;
                    LOGGER.info("  JAR+: {} (pre-discovered from mod JAR)", entry.blockId);
                }
            }
            LOGGER.info("Step 2.5: JAR scan found {} ores, merged {} new (total: {})",
                    jarScanCount, jarMergedCount, compactOres.size());
        } else {
            LOGGER.info("Step 2.5: No ore-like blocks found in mod JARs");
        }

        // ─── Step 2.6: Re-guess rock textures for modded ores with default stone ─
        reGuessRockTextures(compactOres);
        reGuessRockTextures(disabledForRegistration);

        // ─── Step 3: Create creative tab + register blocks/items ────────
        COMPACT_ORES_TAB = FabricItemGroup.builder()
                .icon(() -> {
                    Block first = CompactOreRegistry.getFirstBlock();
                    return first != null ? new ItemStack(first) : ItemStack.EMPTY;
                })
                .title(Component.translatable("itemGroup.compactores.main"))
                .displayItems((displayContext, entries) -> {
                    Set<String> added = new HashSet<>();
                    for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                        Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
                        if (block != null) {
                            entries.accept(new ItemStack(block));
                            added.add(ore.getResourceName());
                        }
                    }
                    for (var entry : BuiltInRegistries.ITEM.entrySet()) {
                        ResourceLocation id = entry.getKey().location();
                        if (MOD_ID.equals(id.getNamespace()) && !added.contains(id.getPath())
                                && CompactOreRegistry.getOreByResourceName(id.getPath()) != null) {
                            entries.accept(new ItemStack(entry.getValue()));
                        }
                    }
                })
                .build();

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
                ResourceLocation.fromNamespaceAndPath(MOD_ID, "main"), COMPACT_ORES_TAB);

        CompactOreRegistry.registerAll(compactOres);
        CompactOreRegistry.preRegisterBlocks(disabledForRegistration);
        totalRegistered = compactOres.size();
        LOGGER.info("Step 3: Registered {} compact ore blocks+items", totalRegistered);

        // ─── Step 4: Generate resource pack ─────────────────────────────
        List<CompactOre> allForResources = new ArrayList<>(compactOres);
        allForResources.addAll(disabledForRegistration);
        resourcePackPath = CompactOreResourceGen.generateResourcePack(allForResources);
        LOGGER.info("Step 4: Resource pack generated at {}", resourcePackPath);

        // ─── Step 5: Register Fabric events ─────────────────────────────

        // Block break handler (spawns extra drops)
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
            if (world.isClientSide()) return;
            if (!(world instanceof ServerLevel serverLevel)) return;

            Block block = state.getBlock();
            if (!(block instanceof CompactOreBlock compactBlock)) return;
            if (compactBlock.getOreData().isUseGetDrops()) return;
            if (player.isCreative()) return;
            if (!compactBlock.canPlayerHarvest(player)) return;

            Block baseBlock = compactBlock.getBaseBlock();
            if (baseBlock == null) return;

            ItemStack tool = player.getMainHandItem();
            BlockState baseState = baseBlock.defaultBlockState();

            int rolls = compactBlock.getRandomRolls();
            for (int i = 0; i < rolls; i++) {
                List<ItemStack> thisRoll = Block.getDrops(baseState, serverLevel, pos, null, player, tool);
                for (ItemStack drop : thisRoll) {
                    Block.popResource(serverLevel, pos, drop);
                }
            }
        });

        // Command registration
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            registerCommands(dispatcher);
        });

        // Player join
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            server.execute(() -> sendStatusToPlayer(player));
        });

        // Server lifecycle
        ServerLifecycleEvents.SERVER_STARTED.register(server -> currentServer = server);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> currentServer = null);

        // Server starting — deferred setup (all registries populated)
        ServerLifecycleEvents.SERVER_STARTING.register(server -> {
            CompactOreWorldGen.init(compactOres);
            if (!commonSetupDone) {
                commonSetupDone = true;
                performCommonSetup();
            }
        });

        // Chunk load (worldgen replacement)
        ServerChunkEvents.CHUNK_LOAD.register((world, chunk) -> {
            CompactOreWorldGen.onChunkLoad(world, chunk);
        });
    }

    // ═══════════════════════════════════════════════════════════════════
    //  COMMON SETUP — deferred until all registries populated
    // ═══════════════════════════════════════════════════════════════════

    private void performCommonSetup() {
        try {
            Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();

            List<AutoDiscoveryCache.OreEntry> allFoundOres = ModdedOreScanner.scanRegistry();
            scanFoundCount = allFoundOres.size();
            LOGGER.info("CommonSetup scan: {} ore-like blocks found in registry", scanFoundCount);

            AutoDiscoveryCache.save(allFoundOres);

            int newConfigs = ModdedOreScanner.generateMissingConfigs(
                    allFoundOres, ModdedOreScanner.getConfiguredOreIds(), disabledOres);
            if (newConfigs > 0) {
                LOGGER.info("Generated {} new TOML config files", newConfigs);
            }

            List<CompactOre> fullList = new ArrayList<>(compactOres);
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
            Map<String, Object> setupGlobals = ConfigLoader.loadGlobalSettings();
            for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    fullList.add(AutoDiscoveryCache.toCompactOre(entry, setupGlobals));
                    knownBaseIds.add(entry.blockId);
                }
            }
            resourcePackPath = CompactOreResourceGen.generateResourcePack(fullList);

            Set<String> registeredBases = new HashSet<>();
            for (CompactOre ore : compactOres) registeredBases.add(ore.getBaseBlockId());
            needRestartNames = new ArrayList<>();
            for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                if (!registeredBases.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    needRestartNames.add(entry.blockId);
                }
            }
            needRestartCount = needRestartNames.size();

            if (needRestartCount > 0) {
                LOGGER.warn("Compact Ores: {} NEW modded ores found — RESTART REQUIRED:", needRestartCount);
                for (String name : needRestartNames) {
                    LOGGER.warn("  NEEDS RESTART: {}", name);
                }
            } else {
                LOGGER.info("Compact Ores: All discovered ores are already registered. No restart needed.");
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            LOGGER.error("Compact Ores: Modded ore scan FAILED!", e);
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  DEBUG CHAT MESSAGES
    // ═══════════════════════════════════════════════════════════════════

    private static void sendStatusToPlayer(ServerPlayer player) {
        int withBlocks = 0;
        int withoutBlocks = 0;
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block b = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (b != null) withBlocks++;
            else withoutBlocks++;
        }

        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        if (lastError != null) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✗ ")
                            .append(Component.translatable("chat.compactores.status.failed"))
                            .withStyle(ChatFormatting.RED)));
        } else if (withoutBlocks > 0 || needRestartCount > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("chat.compactores.status.partial", withBlocks, withBlocks + withoutBlocks)
                            .withStyle(ChatFormatting.YELLOW)));
        } else {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✓ ")
                            .append(Component.translatable("chat.compactores.status.ok", withBlocks))
                            .withStyle(ChatFormatting.GREEN)));
        }

        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("chat.compactores.status.hint")
                        .withStyle(ChatFormatting.DARK_GRAY)));
    }

    private static void sendDebugToPlayer(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        int withBlocks = 0;
        int withoutBlocks = 0;
        List<String> missingBlockNames = new ArrayList<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block b = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (b != null) withBlocks++;
            else { withoutBlocks++; missingBlockNames.add(ore.getBaseBlockId()); }
        }

        int regItems = 0, regBlocks = 0;
        for (var entry : BuiltInRegistries.ITEM.entrySet()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) regItems++;
        }
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) regBlocks++;
        }

        player.sendSystemMessage(prefix.copy().append(
                Component.literal("═══ Compact Ores Port — Status ═══")
                        .withStyle(ChatFormatting.GOLD)));
        player.sendSystemMessage(prefix.copy().append(
                Component.literal("Configs: " + configOreCount + " | Cache: "
                        + cacheOreCount + " (+" + cacheMergedCount + " merged) | JAR: "
                        + jarScanCount + " (+" + jarMergedCount + " new)")
                        .withStyle(ChatFormatting.GREEN)));
        player.sendSystemMessage(prefix.copy().append(
                Component.literal("Registered: " + totalRegistered + " ores → "
                        + regBlocks + " blocks, " + regItems + " items")
                        .withStyle(ChatFormatting.GREEN)));
        player.sendSystemMessage(prefix.copy().append(
                Component.literal("Active: " + withBlocks + " ores with blocks")
                        .withStyle(ChatFormatting.GREEN)));
        if (scanFoundCount > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("Registry scan: " + scanFoundCount + " ore-like blocks found")
                            .withStyle(ChatFormatting.GREEN)));
        }
        if (withoutBlocks > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("⚠ " + withoutBlocks + " ores without registered block:")
                            .withStyle(ChatFormatting.YELLOW)));
            for (String name : missingBlockNames) {
                player.sendSystemMessage(Component.literal("    • " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        if (needRestartCount > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("⚠ " + needRestartCount + " NEW ores need RESTART:")
                            .withStyle(ChatFormatting.YELLOW)));
            for (String name : needRestartNames) {
                player.sendSystemMessage(Component.literal("    • " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        if (lastError != null) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✗ ERROR: " + lastError)
                            .withStyle(ChatFormatting.RED)));
        }
        if (withoutBlocks == 0 && needRestartCount == 0 && lastError == null) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✓ All " + withBlocks + " ores are active!")
                            .withStyle(ChatFormatting.GREEN)));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  /compactores COMMAND
    // ═══════════════════════════════════════════════════════════════════

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("compactores")
                .then(Commands.literal("status")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            sendDebugToPlayer(player);
                            return 1;
                        }))
                .then(Commands.literal("list")
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return cmdListOres(player);
                        }))
                .then(Commands.literal("reload")
                        .requires(src -> src.hasPermission(2))
                        .executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            return cmdReload(player);
                        }))
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayerOrException();
                    sendDebugToPlayer(player);
                    return 1;
                })
        );
    }

    private static int cmdListOres(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        player.sendSystemMessage(prefix.copy().append(
                Component.literal("═══ Список всех руд ═══").withStyle(ChatFormatting.GOLD)));

        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            boolean hasBlock = block != null;
            ChatFormatting color = hasBlock ? ChatFormatting.GREEN : ChatFormatting.RED;
            String status = hasBlock ? "✓" : "✗";
            String info = status + " " + ore.getBaseBlockId()
                    + " → " + ore.getResourceName()
                    + " [rolls:" + ore.getMinRolls() + "-" + ore.getMaxRolls()
                    + ", prob:" + Math.round(ore.getSpawnProbability() * 100) + "%"
                    + ", tex:" + (ore.getOreTexture() != null ? "✓" : "✗")
                    + ", rock:" + (ore.getRockTexture() != null ? "✓" : "✗")
                    + "]";
            player.sendSystemMessage(Component.literal("  " + info).withStyle(color));
        }

        if (!needRestartNames.isEmpty()) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("═══ Ожидают рестарт ═══").withStyle(ChatFormatting.YELLOW)));
            for (String name : needRestartNames) {
                player.sendSystemMessage(Component.literal("  ⏳ " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        return 1;
    }

    private static int cmdReload(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        try {
            List<CompactOre> reloaded = ConfigLoader.loadOres();

            Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();
            List<AutoDiscoveryCache.OreEntry> cached = AutoDiscoveryCache.load();
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : reloaded) knownBaseIds.add(ore.getBaseBlockId());
            Map<String, Object> reloadGlobals = ConfigLoader.loadGlobalSettings();
            int mergedFromCache = 0;
            for (AutoDiscoveryCache.OreEntry entry : cached) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    reloaded.add(AutoDiscoveryCache.toCompactOre(entry, reloadGlobals));
                    knownBaseIds.add(entry.blockId);
                    mergedFromCache++;
                }
            }

            compactOres = reloaded;
            CompactOreRegistry.updateOreData(reloaded);
            CompactOreWorldGen.init(reloaded);

            // Generate resources for ALL registered blocks (including disabled) so they don't lose textures
            List<CompactOre> allForResources = new ArrayList<>(reloaded);
            Set<String> enabledBaseBlocks = new HashSet<>();
            for (CompactOre ore : reloaded) enabledBaseBlocks.add(ore.getBaseBlockId());
            for (Block block : CompactOreRegistry.getAllBlocks().values()) {
                if (block instanceof CompactOreBlock cob) {
                    CompactOre oreData = cob.getOreData();
                    if (oreData != null && !enabledBaseBlocks.contains(oreData.getBaseBlockId())) {
                        allForResources.add(oreData);
                    }
                }
            }
            resourcePackPath = CompactOreResourceGen.generateResourcePack(allForResources);

            // Reprocess loaded chunks with new ore settings
            MinecraftServer server = player.level().getServer();
            if (server != null) {
                server.execute(() -> {
                    try {
                        CompactOreWorldGen.reprocessLoadedChunks(server);
                    } catch (Exception e) {
                        LOGGER.warn("Failed to reprocess loaded chunks during reload", e);
                    }
                });
            }

            int active = 0, noBlock = 0;
            for (CompactOre ore : reloaded) {
                if (CompactOreRegistry.getBlockInstance(ore.getResourceName()) != null) active++;
                else noBlock++;
            }

            if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
                try { rebuildCreativeTab(); } catch (Exception ignored) {}
            }

            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✓ Конфигурация перезагружена!")
                            .withStyle(ChatFormatting.GREEN)));
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("  " + reloaded.size() + " руд в конфиге, "
                            + active + " активных, +" + mergedFromCache + " из кэша")
                            .withStyle(ChatFormatting.GREEN)));

            if (noBlock > 0) {
                player.sendSystemMessage(prefix.copy().append(
                        Component.literal("⚠ " + noBlock + " руд без блока (нужен рестарт)")
                                .withStyle(ChatFormatting.YELLOW)));
            }
            return 1;
        } catch (Exception e) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✗ Ошибка перезагрузки: " + e.getMessage())
                            .withStyle(ChatFormatting.RED)));
            LOGGER.error("Compact Ores reload failed", e);
            return 0;
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    public static Path getResourcePackPath() {
        return resourcePackPath;
    }

    public static List<CompactOre> getCompactOres() {
        return compactOres;
    }

    public static void hotReload(List<CompactOre> newOres) {
        compactOres = newOres;
        CompactOreRegistry.updateOreData(newOres);
        CompactOreWorldGen.init(newOres);

        if (currentServer != null) {
            currentServer.execute(() -> {
                try {
                    CompactOreWorldGen.reprocessLoadedChunks(currentServer);
                } catch (Exception e) {
                    LOGGER.warn("Failed to reprocess loaded chunks", e);
                }
            });
        }

        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
            needsCreativeTabRebuild = true;
            try { rebuildCreativeTab(); } catch (Exception ignored) {}
        }

        LOGGER.info("Compact Ores Port: Hot-reloaded {} ores", newOres.size());
    }

    public static void rebuildCreativeTab() {
        try {
            if (COMPACT_ORES_TAB != null) {
                // 1. Clear our tab's own cached display item collections so buildContents() repopulates them.
                for (Field f : CreativeModeTab.class.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    if (Collection.class.isAssignableFrom(f.getType())) {
                        Collection<?> col = (Collection<?>) f.get(COMPACT_ORES_TAB);
                        if (col != null) col.clear();
                    }
                }

                // 1b. Also reset any boolean "hasSearchBar" / "isBuilt" / "rebuilt" state flags
                for (Field f : CreativeModeTab.class.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers())) continue;
                    f.setAccessible(true);
                    if (f.getType() == boolean.class) {
                        String name = f.getName();
                        // Reset built/initialized flags so tab rebuilds contents
                        if (name.contains("built") || name.contains("Built")
                                || name.contains("init") || name.contains("Init")
                                || name.contains("search") || name.contains("Search")) {
                            continue; // skip search-related flags
                        }
                        // Try setting to false to trigger rebuild
                    }
                }
            }

            // 2. Invalidate ALL non-final static fields in CreativeModeTabs (global cache).
            // This forces tryRebuildTabContents() to re-run buildContents() on all tabs.
            int nulled = 0;
            for (Field f : CreativeModeTabs.class.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())) continue;
                if (Modifier.isFinal(f.getModifiers())) continue;
                f.setAccessible(true);
                if (f.getType() == boolean.class) {
                    f.setBoolean(null, !f.getBoolean(null));
                    nulled++;
                } else if (!f.getType().isPrimitive()) {
                    f.set(null, null);
                    nulled++;
                }
            }
            LOGGER.info("[CompactOres] Invalidated {} creative tab cache fields + cleared tab items", nulled);
        } catch (Exception e) {
            LOGGER.warn("[CompactOres] Could not invalidate creative tab cache: {}", e.getMessage());
        }
        needsCreativeTabRebuild = false;
    }

    /**
     * Re-evaluate rockTexture for modded ores that still have the default "minecraft:block/stone".
     * This fixes ores loaded from old TOML configs/cache that were auto-generated before
     * guessRockTexture() supported modded rock types.
     */
    private static void reGuessRockTextures(List<CompactOre> ores) {
        for (int i = 0; i < ores.size(); i++) {
            CompactOre ore = ores.get(i);
            if (!"minecraft:block/stone".equals(ore.getRockTexture())) continue;
            ResourceLocation blockId = ResourceLocation.parse(ore.getBaseBlockId());
            if ("minecraft".equals(blockId.getNamespace())) continue;
            String better = ModdedOreScanner.guessRockTexture(blockId);
            if (!"minecraft:block/stone".equals(better)) {
                ores.set(i, new CompactOre(
                        ore.getBaseBlockId(), ore.getResourceName(),
                        ore.getMinRolls(), ore.getMaxRolls(), ore.getSpawnProbability(),
                        ore.getOreTexture(), better,
                        ore.isGenerateTexture(), ore.getMaxOreLayerColorDiff(),
                        ore.isRetrogen(), ore.isUseGetDrops(), ore.isLateGeneration()
                ));
                LOGGER.info("Re-guessed rock texture for {}: {}", ore.getBaseBlockId(), better);
            }
        }
    }
}
