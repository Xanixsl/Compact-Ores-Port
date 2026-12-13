package doublenegation.mods.compactores;

import com.mojang.brigadier.CommandDispatcher;
import doublenegation.mods.compactores.cachedb.OreDatabase;
import doublenegation.mods.compactores.config.ConfigLoader;
import doublenegation.mods.compactores.config.ConfigScreenRegistration;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.nio.file.Path;
import java.util.*;

/**
 * Compact Ores Port — a port of the Compact Ores mod by DoubleNegation.
 * <p>
 * Registration flow:
 * 1. Constructor: load TOML configs + auto-discovery cache → register ALL blocks via DeferredRegister
 * 2. CommonSetup: scan full Forge registry → update cache/TOMLs for next restart
 * 3. Next restart: newly discovered ores are now registered from cache/TOML
 */
@Mod(CompactOres.MOD_ID)
public class CompactOres {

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
    private static int phase2RegisteredCount = 0;
    private static int needRestartCount = 0;
    private static List<String> needRestartNames = new ArrayList<>();
    private static String lastError = null;
    private static String modChangeInfo = "unknown";

    /** Effective Fortune cap used only for compact-ore loot rolls. */
    public static final int DEFAULT_MAX_FORTUNE_LEVEL = 10;
    private static int maxFortuneLevel = DEFAULT_MAX_FORTUNE_LEVEL;

    public static int getMaxFortuneLevel() {
        return maxFortuneLevel;
    }

    public static void setMaxFortuneLevel(int value) {
        maxFortuneLevel = Math.max(0, Math.min(255, value));
    }

    // Creative tab (1.20.1 DeferredRegister style)
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MOD_ID);

    public static final RegistryObject<CreativeModeTab> COMPACT_ORES_TAB = CREATIVE_TABS.register("compact_ores_tab",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.compactores"))
                    .icon(() -> {
                        Block first = CompactOreRegistry.getFirstBlock();
                        if (first != null) return new ItemStack(first);
                        return ItemStack.EMPTY;
                    })
                    .displayItems((params, output) -> {
                        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                            if (CompactOreState.isDisabled(ore.getBaseBlockId())) continue;
                            Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
                            if (block != null) {
                                output.accept(block);
                            }
                        }
                    })
                    .build()
    );

    private static List<CompactOre> compactOres;
    private static Path resourcePackPath;

    /** Set to true after hot-reload so creative tabs can be rebuilt on the next client tick. */
    public static volatile boolean needsCreativeTabRebuild = false;
    private static final List<Runnable> runtimeViewListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addRuntimeViewListener(Runnable listener) {
        if (listener != null) runtimeViewListeners.add(listener);
    }

    public static void removeRuntimeViewListener(Runnable listener) {
        runtimeViewListeners.remove(listener);
    }

    /** Refresh creative/JEI/other runtime views after a disabled-state change. */
    public static void refreshRuntimeViews() {
        for (Runnable listener : runtimeViewListeners) {
            try { listener.run(); } catch (Exception e) {
                LOGGER.warn("Compact Ores: runtime view refresh failed", e);
            }
        }
        if (FMLEnvironment.dist == Dist.CLIENT) {
            try { rebuildCreativeTab(); } catch (Exception e) {
                LOGGER.warn("Compact Ores: creative tab refresh failed", e);
            }
        }
    }


    public CompactOres() {
        LOGGER.info("Compact Ores Port initializing...");
        CompactOreBootLog.start("Preparing ore database...");

        // ��� Step 0: Open the incremental database, detect mod changes ��
        OreDatabase database = OreDatabase.get();
        AutoDiscoveryCache.ModChangeResult modChange = AutoDiscoveryCache.checkModsChanged();
        boolean modsChanged = modChange.changed;
        modChangeInfo = modChange.reason;
        if (modsChanged) {
            LOGGER.info("Step 0: Mod list changed ({}). Only new/updated/removed mods are processed.",
                    modChange.reason);
        } else {
            LOGGER.info("Step 0: Mod list unchanged ({} mods) - reusing cached database, no JAR rescan.",
                    database.getModCount());
        }
        CompactOreBootLog.stage("Database ready: " + database.getModCount() + " mods");

        // ��� Step 1: Load ores from TOML configs �����������������������
        compactOres = ConfigLoader.loadOres();
        configOreCount = compactOres.size();
        LOGGER.info("Step 1: Loaded {} ores from TOML configs", configOreCount);
        CompactOreBootLog.stage("Config: " + configOreCount + " ore definitions");

        // Explicitly disabled ores, plus auto-discovered ores from a mod
        // that already has a TOML file but whose section was removed. Both
        // must survive restarts instead of being resurrected by cache/JAR.
        Set<String> suppressed = new LinkedHashSet<>(AutoDiscoveryCache.loadDisabled());
        Set<String> configuredMods = ConfigLoader.getConfiguredMods();
        Set<String> configuredIds = new HashSet<>();
        for (CompactOre ore : compactOres) configuredIds.add(ore.getBaseBlockId());
        for (CompactOre ore : compactOres) {
            LOGGER.info("  CONFIG: {} → {}", ore.getBaseBlockId(), ore.getResourceName());
        }

        // ─── Step 2: Incremental JAR scan for new/updated mods ─────────
        long jarStart = System.currentTimeMillis();
        List<AutoDiscoveryCache.OreEntry> jarOres = ModdedOreScanner.scanModJars();
        jarScanCount = jarOres.size();
        if (!jarOres.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) {
                knownBaseIds.add(ore.getBaseBlockId());
            }
            for (AutoDiscoveryCache.OreEntry entry : jarOres) {
                if (!knownBaseIds.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    jarMergedCount++;
                    LOGGER.info("  JAR+: {} (pre-discovered from mod JAR)", entry.blockId);
                }
            }
            LOGGER.info("Step 2: JAR scan found {} ores, merged {} new (total: {})",
                    jarScanCount, jarMergedCount, compactOres.size());
        } else if (!modsChanged) {
            LOGGER.info("Step 2: JAR scan skipped — no new/updated mods (cache reused)");
        } else {
            LOGGER.info("Step 2: No ore-like blocks found in changed mod JARs");
        }
        CompactOreBootLog.stage("JAR scan: " + jarScanCount + " ore candidates");

        // ─── Step 3: Merge active ores (cached + just scanned) ─────────
        List<AutoDiscoveryCache.OreEntry> discovered = AutoDiscoveryCache.load();
        cacheOreCount = discovered.size();
        if (!discovered.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) {
                knownBaseIds.add(ore.getBaseBlockId());
            }
            for (AutoDiscoveryCache.OreEntry entry : discovered) {
                if (!knownBaseIds.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    cacheMergedCount++;
                    LOGGER.info("  CACHE+: {} (merged from database)", entry.blockId);
                }
            }
            LOGGER.info("Step 3: Database has {} active ores, merged {} new (total: {})",
                    cacheOreCount, cacheMergedCount, compactOres.size());
        } else {
            LOGGER.info("Step 3: Ore database has no active ores yet");
        }
        CompactOreBootLog.stage("Cache: " + cacheOreCount + " known ores");
        long mergeElapsed = System.currentTimeMillis() - jarStart;
        LOGGER.info("Startup ore merge complete in {} ms ({} config + {} JAR + {} cache merged)",
                mergeElapsed, configOreCount, jarMergedCount, cacheMergedCount);

        // ─── Step 3: Register all blocks/items ─────────────────────────
        CompactOreRegistry.setSuppressedBaseIds(suppressed);
        CompactOreRegistry.registerAll(compactOres);
        totalRegistered = compactOres.size();
        LOGGER.info("Step 3: Registered {} compact ore blocks+items via DeferredRegister",
                totalRegistered);
        CompactOreBootLog.stage("Registering " + totalRegistered + " compact ores");

        // ��� Step 4: Generate resource pack �����������������������������
        resourcePackPath = CompactOreResourceGen.generateResourcePack(compactOres, modsChanged);
        LOGGER.info("Step 4: Resource pack generated at {}{}", resourcePackPath,
                modsChanged ? " (forced regen: mod list changed)" : "");
        CompactOreBootLog.stage("Textures: " + compactOres.size() + " ores generated");

        // ─── Step 5: Hook events ────────────────────────────────────────
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        CompactOreRegistry.BLOCKS.register(modBus);
        CompactOreRegistry.ITEMS.register(modBus);
        CREATIVE_TABS.register(modBus);

        // Phase 2: auto-discover ore blocks at LOW priority (after all mods' DeferredRegisters)
        modBus.addListener(EventPriority.LOW, CompactOreRegistry::onRegisterEvent);

        modBus.addListener(this::commonSetup);
        modBus.addListener(this::addPackFinders);

        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new CompactOreWorldGen());

        if (FMLEnvironment.dist == Dist.CLIENT) {
            modBus.addListener(CompactOreClientSetup::onResourceReload);
            modBus.addListener(KeyBindings::registerKeyMappings);
            ConfigScreenRegistration.register();
        }
    }

    /**
     * CommonSetup — ALL mods have registered their blocks.
     * Scan for modded ores and save for next restart.
     */
    private void commonSetup(FMLCommonSetupEvent event) {
        // RegisterEvent has already fired at this point. Merge everything that
        // Phase 2 discovered (vanilla + all loaded mod ore blocks) into the
        // startup list before WorldGen/resource/creative views are built.
        List<CompactOre> phase2 = CompactOreRegistry.getPhase2Ores();
        if (!phase2.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
            int merged = 0;
            for (CompactOre ore : phase2) {
                if (!knownBaseIds.contains(ore.getBaseBlockId())) {
                    compactOres.add(ore);
                    knownBaseIds.add(ore.getBaseBlockId());
                    merged++;
                }
            }
            CompactOreRegistry.mergePhase2Ores();
            phase2RegisteredCount = phase2.size();
            totalRegistered = compactOres.size();
            LOGGER.info("CommonSetup Phase 2 merge: {} new ores (total: {})", merged, totalRegistered);
            CompactOreBootLog.stage("Auto-discovered " + phase2.size() + " more ores");
        }

        CompactOreWorldGen.init(compactOres);
        LOGGER.info("Compact Ores Port: {} ore types active for WorldGen", compactOres.size());

        event.enqueueWork(() -> {
            try {
                long stageStart = System.currentTimeMillis();
                OreDatabase database = OreDatabase.get();

                // ── Incremental registry enrichment for changed mods only ──
                Set<String> modsToScan = database.getModsNeedingRegistryScan();
                if (modsToScan.isEmpty()) {
                    scanFoundCount = database.getActiveOreCount();
                    LOGGER.info("CommonSetup: registry scan skipped — all {} active ores reused from cache",
                            scanFoundCount);
                } else {
                    long registryStart = System.currentTimeMillis();
                    ModdedOreScanner.RegistryScanResult scan =
                            ModdedOreScanner.scanRegistryIncremental(modsToScan);
                    long registryMs = System.currentTimeMillis() - registryStart;
                    database.applyRegistryScan(scan.ores, scan.items, modsToScan, registryMs);
                    scanFoundCount = scan.entries.size();
                    LOGGER.info("CommonSetup: registry scan for {} mod(s) in {} ms — {} ores, {} items",
                            modsToScan.size(), registryMs, scan.ores.size(), scan.items.size());
                }

                // Active ore set (cached unchanged mods + freshly scanned changed mods)
                List<AutoDiscoveryCache.OreEntry> allFoundOres = AutoDiscoveryCache.load();

                // Persist database (harvest/item data + startup cache timings)
                long saveStart = System.currentTimeMillis();
                boolean saved = database.save();
                if (!saved) LOGGER.error("CommonSetup: database save FAILED");
                LOGGER.info("CommonSetup: database saved={} in {} ms", saved,
                        System.currentTimeMillis() - saveStart);

                // Generate TOML configs
                int newConfigs = ModdedOreScanner.generateMissingConfigs(
                        allFoundOres, ModdedOreScanner.getConfiguredOreIds());
                if (newConfigs > 0) {
                    LOGGER.info("Generated {} new TOML config files", newConfigs);
                }

                // Regenerate resource pack with ALL known ores
                List<CompactOre> fullList = new ArrayList<>(compactOres);
                Set<String> knownBaseIds = new HashSet<>();
                for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
                for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                    if (!knownBaseIds.contains(entry.blockId)) {
                        fullList.add(AutoDiscoveryCache.toCompactOre(entry));
                        knownBaseIds.add(entry.blockId);
                    }
                }
                resourcePackPath = CompactOreResourceGen.generateResourcePack(fullList);

                // Count ores needing restart
                Set<String> registeredBases = new HashSet<>();
                for (CompactOre ore : compactOres) registeredBases.add(ore.getBaseBlockId());
                needRestartNames = new ArrayList<>();
                for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                    if (!registeredBases.contains(entry.blockId)) {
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

                LOGGER.info("CommonSetup completed in {} ms", System.currentTimeMillis() - stageStart);
                CompactOreBootLog.finish("Ready: " + totalRegistered + " compact ores");
            } catch (Exception e) {
                lastError = e.getMessage();
                LOGGER.error("Compact Ores: Modded ore scan FAILED!", e);
            }
        });
    }

    // ═══════════════════════════════════════════════════════════════════
    //  DEBUG CHAT MESSAGES
    // ═══════════════════════════════════════════════════════════════════

    /**
     * When player joins world, send a short status line to chat.
     */
    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        if (player == null) return;

        if (player instanceof ServerPlayer sp) {
            sp.getServer().execute(() -> sendStatusToPlayer(sp));
        }
    }

    /**
     * Send a single compact status line on login: green / yellow / red.
     */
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

    /**
     * Send FULL detailed debug status messages to a player in chat.
     */
    private static void sendDebugToPlayer(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        int withBlocks = 0;
        int withoutBlocks = 0;
        List<String> missingBlockNames = new ArrayList<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block b = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (b != null) withBlocks++;
            else {
                withoutBlocks++;
                missingBlockNames.add(ore.getBaseBlockId());
            }
        }

        int forgeItems = 0;
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) forgeItems++;
        }
        int forgeBlocks = 0;
        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) forgeBlocks++;
        }

        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("commands.compactores.status.header")
                        .withStyle(ChatFormatting.GOLD)));
        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("commands.compactores.status.sources",
                        configOreCount, cacheOreCount, cacheMergedCount,
                        jarScanCount, jarMergedCount, phase2RegisteredCount)
                        .withStyle(ChatFormatting.GREEN)));
        player.sendSystemMessage(prefix.copy().append(
                Component.literal("Mod fingerprint: " + modChangeInfo)
                        .withStyle(ChatFormatting.GREEN)));
        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("commands.compactores.status.registered",
                        totalRegistered, forgeBlocks, forgeItems)
                        .withStyle(ChatFormatting.GREEN)));
        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("commands.compactores.status.active", withBlocks)
                        .withStyle(ChatFormatting.GREEN)));
        if (scanFoundCount > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.status.scan", scanFoundCount)
                            .withStyle(ChatFormatting.GREEN)));
        }
        if (withoutBlocks > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.status.missing", withoutBlocks)
                            .withStyle(ChatFormatting.YELLOW)));
            for (String name : missingBlockNames) {
                player.sendSystemMessage(Component.literal("    \u2022 " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        if (needRestartCount > 0) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.status.need_restart", needRestartCount)
                            .withStyle(ChatFormatting.YELLOW)));
            for (String name : needRestartNames) {
                player.sendSystemMessage(Component.literal("    \u2022 " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }
        if (lastError != null) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.status.error", lastError)
                            .withStyle(ChatFormatting.RED)));
        }
        if (withoutBlocks == 0 && needRestartCount == 0 && lastError == null) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.status.all_ok", withBlocks)
                            .withStyle(ChatFormatting.GREEN)));
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  /compactores COMMAND
    // ═══════════════════════════════════════════════════════════════════

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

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
                Component.translatable("commands.compactores.list.header").withStyle(ChatFormatting.GOLD)));

        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            boolean hasBlock = block != null;

            ChatFormatting color = hasBlock ? ChatFormatting.GREEN : ChatFormatting.RED;
            String status = hasBlock ? "\u2713" : "\u2717";
            String info = status + " " + ore.getBaseBlockId()
                    + " \u2192 " + ore.getResourceName()
                    + " [rolls:" + ore.getMinRolls() + "-" + ore.getMaxRolls()
                    + ", prob:" + Math.round(ore.getSpawnProbability() * 100) + "%"
                    + ", tex:" + (ore.getOreTexture() != null ? "\u2713" : "\u2717")
                    + ", rock:" + (ore.getRockTexture() != null ? "\u2713" : "\u2717")
                    + "]";

            player.sendSystemMessage(Component.literal("  " + info).withStyle(color));
        }

        if (!needRestartNames.isEmpty()) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.list.awaiting_restart").withStyle(ChatFormatting.YELLOW)));
            for (String name : needRestartNames) {
                player.sendSystemMessage(Component.literal("  \u23F3 " + name)
                        .withStyle(ChatFormatting.YELLOW));
            }
        }

        return 1;
    }

    private static int cmdReload(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        try {
            long startTime = System.currentTimeMillis();

            // Reload the persisted disabled set first so every view below sees
            // the same runtime state.
            CompactOreState.reload();

            // Step 1: Reload TOML configs
            List<CompactOre> reloaded = ConfigLoader.loadOres();

            Set<String> suppressed = new LinkedHashSet<>(AutoDiscoveryCache.loadDisabled());
            Set<String> configuredMods = ConfigLoader.getConfiguredMods();
            Set<String> configuredIds = new HashSet<>();
            for (CompactOre ore : reloaded) configuredIds.add(ore.getBaseBlockId());

            // Step 2: Merge active ores from the database
            OreDatabase database = OreDatabase.get();
            List<AutoDiscoveryCache.OreEntry> cached = AutoDiscoveryCache.load();
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : reloaded) knownBaseIds.add(ore.getBaseBlockId());
            int mergedFromCache = 0;
            for (AutoDiscoveryCache.OreEntry entry : cached) {
                if (!knownBaseIds.contains(entry.blockId)) {
                    reloaded.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    mergedFromCache++;
                }
            }

            // Step 3: Explicit full registry refresh (user-triggered) -> database
            long registryStart = System.currentTimeMillis();
            ModdedOreScanner.RegistryScanResult scan = ModdedOreScanner.scanRegistryIncremental(null);
            long registryMs = System.currentTimeMillis() - registryStart;
            database.applyRegistryScan(scan.ores, scan.items, database.getPresentModIds(), registryMs);
            if (!database.save()) {
                player.sendSystemMessage(prefix.copy().append(
                        Component.translatable("commands.compactores.reload.error", "database save failed")
                                .withStyle(ChatFormatting.RED)));
            }

            int mergedFromScan = 0;
            for (AutoDiscoveryCache.OreEntry entry : scan.entries) {
                if (!knownBaseIds.contains(entry.blockId)) {
                    reloaded.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    mergedFromScan++;
                }
            }

            // Step 5: Update runtime data (keep auto-discovered Phase 2 ores)
            reloaded = withPhase2(reloaded);
            compactOres = reloaded;
            CompactOreRegistry.setSuppressedBaseIds(suppressed);
            CompactOreRegistry.updateOreData(reloaded);
            CompactOreWorldGen.init(reloaded);

            // Step 6: Invalidate texture cache and force full resource pack regeneration
            CompactOreResourceGen.invalidateCache();
            resourcePackPath = CompactOreResourceGen.generateResourcePack(reloaded, true);

            int active = 0;
            int noBlock = 0;
            for (CompactOre ore : reloaded) {
                if (CompactOreRegistry.getBlockInstance(ore.getResourceName()) != null) active++;
                else noBlock++;
            }

            if (FMLEnvironment.dist == Dist.CLIENT) {
                try { rebuildCreativeTab(); } catch (Exception ignored) {}
            }
            refreshRuntimeViews();

            long elapsed = System.currentTimeMillis() - startTime;

            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.reload.success")
                            .withStyle(ChatFormatting.GREEN)));
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.reload.details",
                            reloaded.size(), active, mergedFromCache, mergedFromScan, elapsed)
                            .withStyle(ChatFormatting.GREEN)));

            if (noBlock > 0) {
                player.sendSystemMessage(prefix.copy().append(
                        Component.translatable("commands.compactores.reload.no_block", noBlock)
                                .withStyle(ChatFormatting.YELLOW)));
            }

            return 1;
        } catch (Exception e) {
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("commands.compactores.reload.error", e.getMessage())
                            .withStyle(ChatFormatting.RED)));
            LOGGER.error("Compact Ores reload failed", e);
            return 0;
        }
    }

    private void addPackFinders(AddPackFindersEvent event) {
        // ── Merge Phase 2 ores (discovered via RegisterEvent) ──────────
        List<CompactOre> phase2 = CompactOreRegistry.getPhase2Ores();
        if (!phase2.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
            int merged = 0;
            for (CompactOre ore : phase2) {
                if (!knownBaseIds.contains(ore.getBaseBlockId())) {
                    compactOres.add(ore);
                    knownBaseIds.add(ore.getBaseBlockId());
                    merged++;
                }
            }
            CompactOreRegistry.mergePhase2Ores();
            phase2RegisteredCount = phase2.size();
            totalRegistered = compactOres.size();
            LOGGER.info("Phase 2 merged: {} new ores from registry scan (total: {})", merged, totalRegistered);

            // Regenerate resource pack with Phase 2 ores included
            resourcePackPath = CompactOreResourceGen.generateResourcePack(compactOres);
            LOGGER.info("Resource pack regenerated with {} ores (including Phase 2)", compactOres.size());
        }

        // Inject generated resource pack for both client assets and server data
        if (resourcePackPath != null) {
            event.addRepositorySource(consumer -> {
                Pack pack = Pack.readMetaAndCreate(
                        "compactores_generated",
                        Component.literal("Compact Ores Port Generated"),
                        true, // required
                        id -> new PathPackResources(id, resourcePackPath, true),
                        event.getPackType(),
                        Pack.Position.BOTTOM,
                        PackSource.BUILT_IN
                );
                if (pack != null) {
                    consumer.accept(pack);
                }
            });
        }
    }

    /**
     * Handle block break events for compact ores.
     * When a compact ore is broken, simulate multiple breaks of the base ore
     * to generate multiplied drops.
     */
    @SubscribeEvent
    public void onBlockBroken(BlockEvent.BreakEvent event) {
        // Drops are handled by CompactOreBlock.getDrops so protection-mod
        // cancellation, explosions, automation and /fill cannot duplicate or
        // lose items. Keep the listener as a compatibility hook only.
    }
    public static List<CompactOre> getCompactOres() {
        return compactOres;
    }

    /**
     * Hot-reload: update the ore list and re-init WorldGen at runtime.
     * Called from the config screen after saving, so no game restart needed.
     *
     * Updates:
     * 1. The static ore list
     * 2. The registry ore data (so CompactOreBlock reads fresh values)
     * 3. WorldGen maps; persistent per-level retrogen index is retained
     */
    /**
     * Ensure Phase 2 auto-discovered ores stay active after a config reload.
     * Config entries win over placeholders for the same base block.
     */
    private static List<CompactOre> withPhase2(List<CompactOre> configured) {
        List<CompactOre> merged = new ArrayList<>(configured);
        Set<String> known = new HashSet<>();
        for (CompactOre ore : merged) known.add(ore.getBaseBlockId());
        for (CompactOre ore : CompactOreRegistry.getPhase2Ores()) {
            if (known.add(ore.getBaseBlockId())) {
                merged.add(ore);
            }
        }
        merged.sort(Comparator.naturalOrder());
        return merged;
    }

    public static void hotReload(List<CompactOre> newOres) {
        List<CompactOre> merged = withPhase2(newOres);
        compactOres = merged;
        CompactOreRegistry.updateOreData(merged);
        CompactOreWorldGen.init(merged);

        // Never rewrite loaded chunks here: player-placed compact blocks must
        // survive config saves. The persistent per-level index decides what is
        // eligible for retrogen on subsequent chunk loads.
        // Schedule creative tab rebuild for the next client tick
        if (FMLEnvironment.dist == Dist.CLIENT) {
            needsCreativeTabRebuild = true;
        }
        refreshRuntimeViews();

        LOGGER.info("Compact Ores Port: Hot-reloaded {} ores", newOres.size());
    }

    /**
     * Force rebuild of ALL creative tabs so the Compact Ores tab AND the
     * search tab reflect the current ore list immediately.
     * Public so OreConfigScreen / CompactOresConfigScreen can call it after
     * resource-pack reload completes.
     */
    @net.minecraftforge.api.distmarker.OnlyIn(Dist.CLIENT)
    public static void rebuildCreativeTab() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc == null || mc.level == null) return;

        net.minecraft.world.flag.FeatureFlagSet flags = mc.level.enabledFeatures();
        boolean perms = mc.player != null && mc.player.canUseGameMasterBlocks();
        net.minecraft.core.HolderLookup.Provider holders = mc.level.registryAccess();

        CreativeModeTab.ItemDisplayParameters params =
                new CreativeModeTab.ItemDisplayParameters(flags, perms, holders);

        // Always explicitly rebuild our tab first
        try {
            COMPACT_ORES_TAB.get().buildContents(params);
        } catch (Exception e) {
            LOGGER.warn("Failed to rebuild compact ores tab directly", e);
        }

        // Also rebuild ALL other tabs (search tab etc.) so changes propagate everywhere
        try {
            for (CreativeModeTab tab : net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB) {
                tab.buildContents(params);
            }
        } catch (Exception ignored) {}

        needsCreativeTabRebuild = false;
        LOGGER.info("Compact Ores Port: Creative tabs rebuilt ({} ores)", CompactOreRegistry.getAllOres().size());
    }
}
