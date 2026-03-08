package doublenegation.mods.compactores;

import com.mojang.brigadier.CommandDispatcher;
import doublenegation.mods.compactores.config.ConfigLoader;
import doublenegation.mods.compactores.config.ConfigScreenRegistration;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.FolderPackResources;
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
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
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
    private static int needRestartCount = 0;
    private static List<String> needRestartNames = new ArrayList<>();
    private static String lastError = null;

    // Creative tab (1.19.2 style)
    public static final CreativeModeTab COMPACT_ORES_TAB = new CreativeModeTab(MOD_ID) {
        @Override
        public ItemStack makeIcon() {
            Block first = CompactOreRegistry.getFirstBlock();
            if (first != null) return new ItemStack(first);
            return ItemStack.EMPTY;
        }

        @Override
        public void fillItemList(NonNullList<ItemStack> items) {
            // Add items for all ores that have a registered block
            Set<String> added = new HashSet<>();
            for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
                if (block != null) {
                    items.add(new ItemStack(block));
                    added.add(ore.getResourceName());
                }
            }
            // Safety net: scan Forge item registry for any of our items not yet added
            for (var entry : ForgeRegistries.ITEMS.getEntries()) {
                ResourceLocation id = entry.getKey().location();
                if (MOD_ID.equals(id.getNamespace()) && !added.contains(id.getPath())
                        && CompactOreRegistry.getOreByResourceName(id.getPath()) != null) {
                    items.add(new ItemStack(entry.getValue()));
                }
            }
        }
    };

    private static List<CompactOre> compactOres;
    private static Path resourcePackPath;

    public static volatile boolean needsCreativeTabRebuild = false;

    public CompactOres() {
        LOGGER.info("Compact Ores Port initializing...");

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

        // ─── Step 2: Merge auto-discovered ores from previous scan ─────
        List<AutoDiscoveryCache.OreEntry> discovered = AutoDiscoveryCache.load();
        cacheOreCount = discovered.size();
        if (!discovered.isEmpty()) {
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : compactOres) {
                knownBaseIds.add(ore.getBaseBlockId());
            }
            for (AutoDiscoveryCache.OreEntry entry : discovered) {
                if (disabledOres.contains(entry.blockId)) {
                    if (!knownBaseIds.contains(entry.blockId)) {
                        disabledForRegistration.add(AutoDiscoveryCache.toCompactOre(entry));
                        knownBaseIds.add(entry.blockId);
                    }
                    LOGGER.info("  CACHE SKIP: {} (disabled, pre-registering block)", entry.blockId);
                    continue;
                }
                if (!knownBaseIds.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry));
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
            for (CompactOre ore : compactOres) {
                knownBaseIds2.add(ore.getBaseBlockId());
            }
            for (AutoDiscoveryCache.OreEntry entry : jarOres) {
                if (disabledOres.contains(entry.blockId)) {
                    if (!knownBaseIds2.contains(entry.blockId)) {
                        disabledForRegistration.add(AutoDiscoveryCache.toCompactOre(entry));
                        knownBaseIds2.add(entry.blockId);
                    }
                    LOGGER.info("  JAR SKIP: {} (disabled, pre-registering block)", entry.blockId);
                    continue;
                }
                if (!knownBaseIds2.contains(entry.blockId)) {
                    compactOres.add(AutoDiscoveryCache.toCompactOre(entry));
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

        // ─── Step 3: Register all blocks/items ─────────────────────────
        CompactOreRegistry.registerAll(compactOres);
        CompactOreRegistry.preRegisterBlocks(disabledForRegistration);
        totalRegistered = compactOres.size();
        LOGGER.info("Step 3: Registered {} compact ore blocks+items via DeferredRegister",
                totalRegistered);

        // ─── Step 4: Generate resource pack ─────────────────────────────
        resourcePackPath = CompactOreResourceGen.generateResourcePack(compactOres);
        LOGGER.info("Step 4: Resource pack generated at {}", resourcePackPath);

        // ─── Step 5: Hook events ────────────────────────────────────────
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        CompactOreRegistry.BLOCKS.register(modBus);
        CompactOreRegistry.ITEMS.register(modBus);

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
        CompactOreWorldGen.init(compactOres);
        LOGGER.info("Compact Ores Port: {} ore types active for WorldGen", compactOres.size());

        event.enqueueWork(() -> {
            try {
                Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();

                // Scan full registry
                List<AutoDiscoveryCache.OreEntry> allFoundOres = ModdedOreScanner.scanRegistry();
                scanFoundCount = allFoundOres.size();
                LOGGER.info("CommonSetup scan: {} ore-like blocks found in registry", scanFoundCount);

                // Save cache for next restart
                AutoDiscoveryCache.save(allFoundOres);

                // Generate TOML configs
                int newConfigs = ModdedOreScanner.generateMissingConfigs(
                        allFoundOres, ModdedOreScanner.getConfiguredOreIds(), disabledOres);
                if (newConfigs > 0) {
                    LOGGER.info("Generated {} new TOML config files", newConfigs);
                }

                // Regenerate resource pack with ALL known ores
                List<CompactOre> fullList = new ArrayList<>(compactOres);
                Set<String> knownBaseIds = new HashSet<>();
                for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
                for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                    if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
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
        });
    }

    // ═══════════════════════════════════════════════════════════════════
    //  DEBUG CHAT MESSAGES
    // ═══════════════════════════════════════════════════════════════════

    /**
     * When player joins world, send a short status line to chat.
     * Detailed info is available via /compactores status.
     */
    @SubscribeEvent
    public void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        Player player = event.getEntity();
        if (player == null) return;

        if (player instanceof ServerPlayer sp) {
            sp.getServer().execute(() -> {
                sp.getServer().execute(() -> sendStatusToPlayer(sp));
            });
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
            // ── RED: error ──
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✗ ")
                            .append(Component.translatable("chat.compactores.status.failed"))
                            .withStyle(ChatFormatting.RED)));
        } else if (withoutBlocks > 0 || needRestartCount > 0) {
            // ── YELLOW: partial ──
            player.sendSystemMessage(prefix.copy().append(
                    Component.translatable("chat.compactores.status.partial", withBlocks, withBlocks + withoutBlocks)
                            .withStyle(ChatFormatting.YELLOW)));
        } else {
            // ── GREEN: all ok ──
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✓ ")
                            .append(Component.translatable("chat.compactores.status.ok", withBlocks))
                            .withStyle(ChatFormatting.GREEN)));
        }

        // Small hint about /compactores
        player.sendSystemMessage(prefix.copy().append(
                Component.translatable("chat.compactores.status.hint")
                        .withStyle(ChatFormatting.DARK_GRAY)));
    }

    /**
     * Send FULL detailed debug status messages to a player in chat.
     * Used by /compactores status command.
     */
    private static void sendDebugToPlayer(ServerPlayer player) {
        MutableComponent prefix = Component.literal("[Compact Ores] ").withStyle(ChatFormatting.AQUA);

        // Count how many actually have blocks in the registry
        int withBlocks = 0;
        int withoutBlocks = 0;
        List<String> missingBlockNames = new ArrayList<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            Block b = CompactOreRegistry.getBlockInstance(ore.getResourceName());
            if (b != null) {
                withBlocks++;
            } else {
                withoutBlocks++;
                missingBlockNames.add(ore.getBaseBlockId());
            }
        }

        // Count items in Forge registry with our namespace
        int forgeItems = 0;
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) {
                forgeItems++;
            }
        }
        int forgeBlocks = 0;
        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) {
                forgeBlocks++;
            }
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
                        + forgeBlocks + " blocks, " + forgeItems + " items")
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

        // Also show ores that need restart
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
            // Re-read configs
            List<CompactOre> reloaded = ConfigLoader.loadOres();

            // Merge cache (skip disabled)
            Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();
            List<AutoDiscoveryCache.OreEntry> cached = AutoDiscoveryCache.load();
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : reloaded) knownBaseIds.add(ore.getBaseBlockId());
            int mergedFromCache = 0;
            for (AutoDiscoveryCache.OreEntry entry : cached) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    reloaded.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    mergedFromCache++;
                }
            }

            // Apply
            compactOres = reloaded;
            CompactOreRegistry.updateOreData(reloaded);
            CompactOreWorldGen.init(reloaded);
            resourcePackPath = CompactOreResourceGen.generateResourcePack(reloaded);

            // Count active
            int active = 0;
            int noBlock = 0;
            for (CompactOre ore : reloaded) {
                if (CompactOreRegistry.getBlockInstance(ore.getResourceName()) != null) {
                    active++;
                } else {
                    noBlock++;
                }
            }

            // Rebuild creative tab
            if (FMLEnvironment.dist == Dist.CLIENT) {
                try { rebuildCreativeTab(); } catch (Exception ignored) {}
            }

            // ── Success (GREEN) ──
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✓ Конфигурация перезагружена!")
                            .withStyle(ChatFormatting.GREEN)));
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("  " + reloaded.size() + " руд в конфиге, "
                            + active + " активных, +" + mergedFromCache + " из кэша")
                            .withStyle(ChatFormatting.GREEN)));

            // ── Warning for ores without blocks (YELLOW) ──
            if (noBlock > 0) {
                player.sendSystemMessage(prefix.copy().append(
                        Component.literal("⚠ " + noBlock + " руд без блока (нужен рестарт)")
                                .withStyle(ChatFormatting.YELLOW)));
            }

            return 1;
        } catch (Exception e) {
            // ── Error (RED) ──
            player.sendSystemMessage(prefix.copy().append(
                    Component.literal("✗ Ошибка перезагрузки: " + e.getMessage())
                            .withStyle(ChatFormatting.RED)));
            LOGGER.error("Compact Ores reload failed", e);
            return 0;
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PACK FINDERS
    // ═══════════════════════════════════════════════════════════════════

    private void addPackFinders(AddPackFindersEvent event) {
        if (resourcePackPath != null) {
            event.addRepositorySource((consumer, factory) -> {
                Pack pack = Pack.create(
                        "compactores_generated",
                        true,
                        () -> new FolderPackResources(resourcePackPath.toFile()),
                        factory,
                        Pack.Position.BOTTOM,
                        PackSource.BUILT_IN
                );
                if (pack != null) {
                    consumer.accept(pack);
                }
            });
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  BLOCK BREAK HANDLER
    // ═══════════════════════════════════════════════════════════════════

    @SubscribeEvent
    public void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!(event.getLevel() instanceof ServerLevel serverLevel)) return;

        BlockState state = event.getState();
        Block block = state.getBlock();

        if (!(block instanceof CompactOreBlock compactBlock)) return;
        if (compactBlock.getOreData().isUseGetDrops()) return;

        Player player = event.getPlayer();
        if (player.isCreative()) return;
        if (!compactBlock.canPlayerHarvest(player)) return;

        Block baseBlock = compactBlock.getBaseBlock();
        if (baseBlock == null) return;

        BlockPos pos = event.getPos();
        ItemStack tool = player.getMainHandItem();
        BlockState baseState = baseBlock.defaultBlockState();

        int rolls = compactBlock.getRandomRolls();
        for (int i = 0; i < rolls; i++) {
            List<ItemStack> thisRoll = Block.getDrops(baseState, serverLevel, pos, null, player, tool);
            for (ItemStack drop : thisRoll) {
                Block.popResource(serverLevel, pos, drop);
            }
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  PUBLIC API
    // ═══════════════════════════════════════════════════════════════════

    public static List<CompactOre> getCompactOres() {
        return compactOres;
    }

    /**
     * Hot-reload: update the ore list and re-init WorldGen at runtime.
     */
    public static void hotReload(List<CompactOre> newOres) {
        compactOres = newOres;
        CompactOreRegistry.updateOreData(newOres);
        CompactOreWorldGen.init(newOres);

        try {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                server.execute(() -> {
                    try {
                        CompactOreWorldGen.reprocessLoadedChunks(server);
                    } catch (Exception e) {
                        LOGGER.warn("Failed to reprocess loaded chunks", e);
                    }
                });
            }
        } catch (Exception e) {
            LOGGER.warn("Failed to schedule chunk reprocessing", e);
        }

        if (FMLEnvironment.dist == Dist.CLIENT) {
            needsCreativeTabRebuild = true;
            try { rebuildCreativeTab(); } catch (Exception ignored) {}
        }

        LOGGER.info("Compact Ores Port: Hot-reloaded {} ores", newOres.size());
    }

    /**
     * Force-rebuild creative tabs by clearing the item cache via reflection.
     */
    @net.minecraftforge.api.distmarker.OnlyIn(Dist.CLIENT)
    public static void rebuildCreativeTab() {
        try {
            Field displayItemsField = null;
            try {
                displayItemsField = CreativeModeTab.class.getDeclaredField("displayItems");
            } catch (NoSuchFieldException ignored) {}
            if (displayItemsField == null) {
                for (Field f : CreativeModeTab.class.getDeclaredFields()) {
                    int mods = f.getModifiers();
                    if (!java.lang.reflect.Modifier.isStatic(mods)
                            && (Collection.class.isAssignableFrom(f.getType())
                                || f.getType() == NonNullList.class)) {
                        displayItemsField = f;
                        break;
                    }
                }
            }
            if (displayItemsField != null) {
                displayItemsField.setAccessible(true);
                for (CreativeModeTab tab : CreativeModeTab.TABS) {
                    if (tab != null) {
                        try { displayItemsField.set(tab, null); } catch (Exception ignored) {}
                    }
                }
            }


        } catch (Exception e) {
            LOGGER.warn("Failed to rebuild creative tabs: {}", e.getMessage());
        }
        needsCreativeTabRebuild = false;
    }
}
