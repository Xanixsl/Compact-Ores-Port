package doublenegation.mods.compactores;

import com.mojang.brigadier.CommandDispatcher;
import doublenegation.mods.compactores.config.ConfigLoader;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.client.itemgroup.FabricItemGroupBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.*;

/**
 * Compact Ores Port — Fabric 1.19.2 entry point.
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

    // Creative tab (Fabric API)
    public static CreativeModeTab COMPACT_ORES_TAB;

    @Override
    public void onInitialize() {
        LOGGER.info("Compact Ores Port (Fabric) initializing...");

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
            for (CompactOre ore : compactOres) knownBaseIds.add(ore.getBaseBlockId());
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
            for (CompactOre ore : compactOres) knownBaseIds2.add(ore.getBaseBlockId());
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

        // ─── Step 3: Create creative tab + register blocks/items ────────
        COMPACT_ORES_TAB = FabricItemGroupBuilder.create(
                        new ResourceLocation(MOD_ID, "main"))
                .icon(() -> {
                    Block first = CompactOreRegistry.getFirstBlock();
                    return first != null ? new ItemStack(first) : ItemStack.EMPTY;
                })
                .appendItems(items -> {
                    Set<String> added = new HashSet<>();
                    for (CompactOre ore : CompactOreRegistry.getAllOres()) {
                        Block block = CompactOreRegistry.getBlockInstance(ore.getResourceName());
                        if (block != null) {
                            items.add(new ItemStack(block));
                            added.add(ore.getResourceName());
                        }
                    }
                    for (var entry : Registry.ITEM.entrySet()) {
                        ResourceLocation id = entry.getKey().location();
                        if (MOD_ID.equals(id.getNamespace()) && !added.contains(id.getPath())
                                && CompactOreRegistry.getOreByResourceName(id.getPath()) != null) {
                            items.add(new ItemStack(entry.getValue()));
                        }
                    }
                })
                .build();

        CompactOreRegistry.registerAll(compactOres);
        CompactOreRegistry.preRegisterBlocks(disabledForRegistration);
        totalRegistered = compactOres.size();
        LOGGER.info("Step 3: Registered {} compact ore blocks+items", totalRegistered);

        // ─── Step 4: Generate resource pack ─────────────────────────────
        resourcePackPath = CompactOreResourceGen.generateResourcePack(compactOres);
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
            for (AutoDiscoveryCache.OreEntry entry : allFoundOres) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    fullList.add(AutoDiscoveryCache.toCompactOre(entry));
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
        for (var entry : Registry.ITEM.entrySet()) {
            if (MOD_ID.equals(entry.getKey().location().getNamespace())) regItems++;
        }
        for (var entry : Registry.BLOCK.entrySet()) {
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
            int mergedFromCache = 0;
            for (AutoDiscoveryCache.OreEntry entry : cached) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    reloaded.add(AutoDiscoveryCache.toCompactOre(entry));
                    knownBaseIds.add(entry.blockId);
                    mergedFromCache++;
                }
            }

            compactOres = reloaded;
            CompactOreRegistry.updateOreData(reloaded);
            CompactOreWorldGen.init(reloaded);
            resourcePackPath = CompactOreResourceGen.generateResourcePack(reloaded);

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
