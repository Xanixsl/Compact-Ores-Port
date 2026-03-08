package doublenegation.mods.compactores;

import doublenegation.mods.compactores.config.ConfigLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

@Environment(EnvType.CLIENT)
public class OreConfigScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int C_GOLD   = 0xFFFFAA00;
    private static final int C_GREEN  = 0xFF55FF55;
    private static final int C_RED    = 0xFFFF5555;
    private static final int C_GRAY   = 0xFFAAAAAA;
    private static final int C_WHITE  = 0xFFFFFFFF;
    private static final int C_YELLOW = 0xFFFFFF55;

    private static final String ALL_MODS = "__all__";

    private final Screen parentScreen;

    final List<OreEntry> oreEntries = new ArrayList<>();
    private final List<OreEntry> filteredEntries = new ArrayList<>();
    private final List<String> modList = new ArrayList<>();

    private OreListWidget oreList;
    private EditBox addOreBox;
    private EditBox searchBox;
    private Button addBtn, browseBtn, saveBtn;
    private Button selectAllBtn, deselectAllBtn;
    private Button modFilterBtn;
    private Button enableModBtn, disableModBtn;

    private String selectedMod = ALL_MODS;
    private String searchText = "";
    private boolean modDropdownOpen = false;
    private int dropdownX, dropdownY, dropdownW;
    private final List<String> dropdownItems = new ArrayList<>();
    private int dropdownScrollOffset = 0;
    private final Set<String> collapsedMods = new HashSet<>();

    // Pending tooltip from list entries — rendered outside scissor context
    private List<Component> pendingListTooltip;
    private int pendingTipX, pendingTipY;

    private String statusMessage = "";
    private int statusColor = C_GRAY;
    private long statusFadeTime = 0;
    boolean dirty = false;

    public OreConfigScreen(Screen parent) {
        super(Component.translatable("gui.compactores.oreconfig.title"));
        this.parentScreen = parent;
        buildOreEntries();
    }

    // Prevent default background rendering (blur/darken) since we draw our own
    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    void buildOreEntries() {
        oreEntries.clear();

        Set<String> enabledIds = new HashSet<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            enabledIds.add(ore.getBaseBlockId());
        }

        Set<String> seen = new HashSet<>();
        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            String modId = blockId.getNamespace();
            String fullId = blockId.toString();

            if (CompactOres.MOD_ID.equals(modId)) continue;
            if (seen.contains(fullId)) continue;
            if (!isLikelyOre(block, blockId) && !enabledIds.contains(fullId)) continue;

            seen.add(fullId);
            boolean enabled = enabledIds.contains(fullId);
            boolean registered = CompactOreRegistry.isBaseBlockRegistered(fullId);
            oreEntries.add(new OreEntry(fullId, modId, enabled, registered));
        }

        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            String fullId = ore.getBaseBlockId();
            if (!seen.contains(fullId)) {
                seen.add(fullId);
                String modId = fullId.contains(":") ? fullId.substring(0, fullId.indexOf(':')) : "minecraft";
                oreEntries.add(0, new OreEntry(fullId, modId, true, true));
            }
        }

        oreEntries.sort((a, b) -> {
            if (a.enabled != b.enabled) return a.enabled ? -1 : 1;
            int mc = a.modId.compareTo(b.modId);
            if (mc != 0) return mc;
            return a.blockId.compareTo(b.blockId);
        });

        rebuildModList();
        applyFilter();
    }

    private void rebuildModList() {
        Set<String> mods = new LinkedHashSet<>();
        for (OreEntry e : oreEntries) mods.add(e.modId);
        modList.clear();
        modList.addAll(mods.stream().sorted().collect(Collectors.toList()));
    }

    private void applyFilter() {
        filteredEntries.clear();
        String lowerSearch = searchText.toLowerCase();
        for (OreEntry e : oreEntries) {
            if (!ALL_MODS.equals(selectedMod) && !e.modId.equals(selectedMod)) continue;
            if (!lowerSearch.isEmpty()) {
                boolean matchId = e.blockId.toLowerCase().contains(lowerSearch);
                boolean matchMod = e.modId.toLowerCase().contains(lowerSearch);
                Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(e.blockId)).orElse(null);
                boolean matchName = block != null && block.getName().getString().toLowerCase().contains(lowerSearch);
                if (!matchId && !matchMod && !matchName) continue;
            }
            filteredEntries.add(e);
        }
        if (oreList != null) oreList.refreshEntries();
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int panelW = Math.min(420, this.width - 20);
        int panelLeft = cx - panelW / 2;
        int btnH = 20;

        // ── Row 1: Mod filter + Search ──
        int filterW = Math.min(160, panelW / 3);
        int searchW = panelW - filterW - 4;

        modFilterBtn = addRenderableWidget(Button.builder(getModFilterLabel(), b -> toggleDropdown())
                .bounds(panelLeft, 32, filterW, btnH).build());
        dropdownX = panelLeft;
        dropdownY = 32 + btnH;
        dropdownW = filterW;

        searchBox = new EditBox(this.font, panelLeft + filterW + 4, 32, searchW, btnH,
                Component.translatable("gui.compactores.oreconfig.search"));
        searchBox.setMaxLength(100);
        searchBox.setValue(searchText);
        searchBox.setResponder(text -> { searchText = text; applyFilter(); });
        addRenderableWidget(searchBox);

        // ── Row 2: Select All / Deselect All / Enable Mod / Disable Mod ──
        int btn4W = (panelW - 12) / 4;
        int row2Y = 56;

        selectAllBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.select_all"),
                b -> { for (OreEntry e : filteredEntries) e.enabled = true; dirty = true; applyFilter(); updateSelectionButtons(); })
                .bounds(panelLeft, row2Y, btn4W, btnH).build());

        deselectAllBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.deselect_all"),
                b -> { for (OreEntry e : filteredEntries) e.enabled = false; dirty = true; applyFilter(); updateSelectionButtons(); })
                .bounds(panelLeft + btn4W + 4, row2Y, btn4W, btnH).build());

        enableModBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.enable_mod"),
                b -> toggleModOres(true))
                .bounds(panelLeft + (btn4W + 4) * 2, row2Y, btn4W, btnH).build());

        disableModBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.disable_mod"),
                b -> toggleModOres(false))
                .bounds(panelLeft + (btn4W + 4) * 3, row2Y, btn4W, btnH).build());

        updateSelectionButtons();

        // ── Ore list — extra gap to avoid overlap ──
        int listTop = 80;
        int listBot = this.height - 80;
        if (listBot > listTop + 24) {
            oreList = new OreListWidget(this.minecraft, this.width, listTop, listBot, 24, cx);
            addRenderableWidget(oreList);
        }

        // ── Bottom area: Add/Browse row + Save/Back row ──
        int midY = this.height - 72;
        int browseW = 90;
        int addBtnW = 55;
        int boxW = panelW - browseW - addBtnW - 8;

        addOreBox = new EditBox(this.font, panelLeft, midY, boxW, btnH,
                Component.translatable("gui.compactores.oreconfig.add_hint"));
        addOreBox.setSuggestion(Component.translatable("gui.compactores.oreconfig.add_hint").getString());
        addOreBox.setMaxLength(200);
        addOreBox.setResponder(text -> {
            addOreBox.setSuggestion(text.isEmpty()
                    ? Component.translatable("gui.compactores.oreconfig.add_hint").getString()
                    : "");
        });
        addRenderableWidget(addOreBox);

        addBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.add_btn"), b -> addOreManually())
                .bounds(panelLeft + boxW + 4, midY, addBtnW, btnH).build());

        browseBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.browse_btn").withStyle(ChatFormatting.AQUA),
                b -> openBrowser())
                .bounds(panelLeft + boxW + addBtnW + 8, midY, browseW, btnH).build());

        int botY = this.height - 46;
        int halfW = (panelW - 6) / 2;

        saveBtn = addRenderableWidget(Button.builder(
                Component.translatable("gui.compactores.oreconfig.save").withStyle(ChatFormatting.GREEN),
                b -> saveAndApply())
                .bounds(panelLeft, botY, halfW, btnH).build());

        addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose())
                .bounds(panelLeft + halfW + 6, botY, halfW, btnH).build());
    }

    private Component getModFilterLabel() {
        if (ALL_MODS.equals(selectedMod)) {
            return Component.translatable("gui.compactores.oreconfig.all_mods");
        }
        // Trim mod name to fit button
        String label = selectedMod;
        int maxW = dropdownW - 12;
        if (font != null && font.width(label) > maxW) {
            while (label.length() > 3 && font.width(label + "...") > maxW) {
                label = label.substring(0, label.length() - 1);
            }
            label += "...";
        }
        return Component.literal("\u25BC " + label).withStyle(ChatFormatting.AQUA);
    }

    private void toggleDropdown() {
        modDropdownOpen = !modDropdownOpen;
        if (modDropdownOpen) {
            dropdownItems.clear();
            dropdownItems.add(ALL_MODS);
            dropdownItems.addAll(modList);
            dropdownScrollOffset = 0;
        }
    }

    private void selectModFromDropdown(String mod) {
        selectedMod = mod;
        modDropdownOpen = false;
        if (modFilterBtn != null) modFilterBtn.setMessage(getModFilterLabel());
        updateSelectionButtons();
        applyFilter();
    }

    private void toggleModOres(boolean enable) {
        String targetMod = ALL_MODS.equals(selectedMod) ? null : selectedMod;
        for (OreEntry e : oreEntries) {
            if (targetMod == null || e.modId.equals(targetMod)) e.enabled = enable;
        }
        dirty = true;
        applyFilter();
        updateSelectionButtons();
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mx, int my, float pt) {
        guiGraphics.fill(0, 0, this.width, this.height, 0xC0101010);
        int cx = this.width / 2;

        guiGraphics.fill(0, 0, this.width, 28, 0xC0080808);
        guiGraphics.fill(0, 28, this.width, 29, 0x60FFAA00);
        guiGraphics.fill(0, 29, this.width, 30, 0x20FFAA00);

        guiGraphics.drawCenteredString(this.font,
                Component.translatable("gui.compactores.oreconfig.title")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                cx, 2, C_GOLD);

        int totalEnabled = 0, filteredEnabled = 0;
        for (OreEntry e : oreEntries) if (e.enabled) totalEnabled++;
        for (OreEntry e : filteredEntries) if (e.enabled) filteredEnabled++;

        String statsText;
        if (ALL_MODS.equals(selectedMod) && searchText.isEmpty()) {
            statsText = Component.translatable("gui.compactores.oreconfig.subtitle_count",
                    totalEnabled, oreEntries.size()).getString();
        } else {
            statsText = Component.translatable("gui.compactores.oreconfig.subtitle_filtered",
                    filteredEnabled, filteredEntries.size(), totalEnabled, oreEntries.size()).getString();
        }
        guiGraphics.drawCenteredString(this.font, statsText, cx, 16, C_GRAY);

        guiGraphics.fill(0, this.height - 80, this.width, this.height, 0xC0080808);
        guiGraphics.fill(0, this.height - 81, this.width, this.height - 80, 0x20FFAA00);
        guiGraphics.fill(0, this.height - 80, this.width, this.height - 79, 0x60FFAA00);

        if (!ALL_MODS.equals(selectedMod)) {
            int modCount = 0, modEnabled = 0;
            for (OreEntry e : oreEntries) {
                if (e.modId.equals(selectedMod)) { modCount++; if (e.enabled) modEnabled++; }
            }
            String modInfo = Component.translatable("gui.compactores.oreconfig.mod_info",
                    selectedMod, modEnabled, modCount).getString();
            guiGraphics.drawString(this.font, modInfo, 6, this.height - 22, 0xFF888888);
        }

        if (!statusMessage.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now < statusFadeTime) {
                float ratio = Math.min(1f, (statusFadeTime - now) / 4000f);
                int alpha = (int) (ratio * 255) << 24;
                guiGraphics.drawCenteredString(this.font, statusMessage, cx,
                        this.height - 10, alpha | (statusColor & 0xFFFFFF));
            } else {
                statusMessage = "";
            }
        }

        if (dirty) {
            guiGraphics.drawString(this.font,
                    Component.translatable("gui.compactores.config.unsaved").withStyle(ChatFormatting.YELLOW),
                    4, this.height - 10, C_YELLOW);
        }

        pendingListTooltip = null;
        // When dropdown is open, pass fake mouse coords so underlying widgets don't highlight
        int renderMx = modDropdownOpen ? -1 : mx;
        int renderMy = modDropdownOpen ? -1 : my;
        super.render(guiGraphics, renderMx, renderMy, pt);

        // Gradient edges & accent borders for ore list (moved here since render() is final on AbstractWidget)
        if (oreList != null) {
            int w = this.width;
            int ly0 = oreList.getY();
            int ly1 = oreList.getY() + oreList.getHeight();
            for (int i = 0; i < 12; i++) {
                int a = (int)(200 * (1.0f - (float)i / 12));
                guiGraphics.fill(0, ly0 + i, w, ly0 + i + 1, (a << 24) | 0x101010);
            }
            for (int i = 0; i < 12; i++) {
                int a = (int)(200 * ((float)(i + 1) / 12));
                guiGraphics.fill(0, ly1 - 12 + i, w, ly1 - 12 + i + 1, (a << 24) | 0x101010);
            }
            guiGraphics.fill(0, ly0, w, ly0 + 1, 0x50FFAA00);
            guiGraphics.fill(0, ly1 - 1, w, ly1, 0x50FFAA00);
        }

        if (!modDropdownOpen) {
            // Render list tooltip outside scissor context so it's not clipped
            if (pendingListTooltip != null) {
                guiGraphics.setComponentTooltipForNextFrame(this.font, pendingListTooltip, pendingTipX, pendingTipY);
            }

            renderButtonTooltip(guiGraphics, addBtn,       "gui.compactores.oreconfig.tooltip.add",        mx, my);
            renderButtonTooltip(guiGraphics, browseBtn,    "gui.compactores.oreconfig.tooltip.browse",     mx, my);
            renderButtonTooltip(guiGraphics, saveBtn,      "gui.compactores.oreconfig.tooltip.save",       mx, my);
            renderButtonTooltip(guiGraphics, modFilterBtn, "gui.compactores.oreconfig.tooltip.mod_filter", mx, my);
            renderButtonTooltip(guiGraphics, enableModBtn, "gui.compactores.oreconfig.tooltip.enable_mod", mx, my);
            renderButtonTooltip(guiGraphics, disableModBtn,"gui.compactores.oreconfig.tooltip.disable_mod",mx, my);
        }

        // ── Render dropdown over everything ──
        if (modDropdownOpen) {
            // Dim overlay to visually block underlying widgets
            guiGraphics.fill(0, 0, this.width, this.height, 0x60000000);
            renderModDropdown(guiGraphics, mx, my);
        }
    }

    private int getDropdownMaxVisible() {
        int itemH = 14;
        return Math.min(dropdownItems.size(), (this.height - dropdownY - 20) / itemH);
    }

    private void renderModDropdown(GuiGraphics guiGraphics, int mx, int my) {
        int itemH = 14;
        int maxVisible = getDropdownMaxVisible();
        int ddHeight = maxVisible * itemH + 4;

        // Clamp scroll offset
        int maxScroll = Math.max(0, dropdownItems.size() - maxVisible);
        if (dropdownScrollOffset > maxScroll) dropdownScrollOffset = maxScroll;
        if (dropdownScrollOffset < 0) dropdownScrollOffset = 0;

        // Dropdown renders above all other widgets

        // Background
        guiGraphics.fill(dropdownX - 1, dropdownY - 1, dropdownX + dropdownW + 1, dropdownY + ddHeight + 1, 0xFF333333);
        guiGraphics.fill(dropdownX, dropdownY, dropdownX + dropdownW, dropdownY + ddHeight, 0xF0222222);

        for (int i = 0; i < maxVisible; i++) {
            int dataIdx = i + dropdownScrollOffset;
            if (dataIdx >= dropdownItems.size()) break;
            String mod = dropdownItems.get(dataIdx);
            int iy = dropdownY + 2 + i * itemH;
            boolean hov = mx >= dropdownX && mx < dropdownX + dropdownW && my >= iy && my < iy + itemH;

            if (hov) guiGraphics.fill(dropdownX, iy, dropdownX + dropdownW, iy + itemH, 0x40FFAA00);

            boolean isSel = mod.equals(selectedMod);
            String display;
            if (ALL_MODS.equals(mod)) {
                display = Component.translatable("gui.compactores.oreconfig.all_mods_plain").getString();
            } else {
                // Count ores for this mod
                int cnt = 0;
                for (OreEntry e : oreEntries) if (e.modId.equals(mod)) cnt++;
                display = mod + " (" + cnt + ")";
            }

            // Trim text to fit
            int maxTxtW = dropdownW - 8;
            if (font.width(display) > maxTxtW) {
                while (display.length() > 3 && font.width(display + "...") > maxTxtW) {
                    display = display.substring(0, display.length() - 1);
                }
                display += "...";
            }

            int color = isSel ? 0xFFFFFF55 : (hov ? 0xFFFFFFFF : 0xFFBBBBBB);
            guiGraphics.drawString(this.font, (isSel ? "\u25B6 " : "  ") + display, dropdownX + 4, iy + 2, color);
        }

        // Scroll indicators
        if (dropdownScrollOffset > 0) {
            guiGraphics.drawCenteredString(this.font, "\u25B2", dropdownX + dropdownW / 2, dropdownY - 1, 0x80FFFFFF);
        }
        if (dropdownScrollOffset < maxScroll) {
            guiGraphics.drawCenteredString(this.font, "\u25BC", dropdownX + dropdownW / 2, dropdownY + ddHeight - 2, 0x80FFFFFF);
        }

    }

    private void renderButtonTooltip(GuiGraphics guiGraphics, Button btn, String langKey, int mx, int my) {
        if (btn != null && btn.isMouseOver(mx, my)) {
            String raw = Component.translatable(langKey).getString();
            List<Component> lines = new java.util.ArrayList<>();
            for (String line : raw.split("\n")) lines.add(Component.literal(line));
            guiGraphics.setComponentTooltipForNextFrame(this.font, lines, mx, my);
        }
    }

    private void openBrowser() {
        if (this.minecraft != null) this.minecraft.setScreen(new OreBrowserScreen(this));
    }

    private void updateSelectionButtons() {
        boolean allEnabled = true, allDisabled = true;
        for (OreEntry e : filteredEntries) {
            if (e.enabled) allDisabled = false;
            else allEnabled = false;
        }
        if (selectAllBtn != null) selectAllBtn.active = !allEnabled;
        if (deselectAllBtn != null) deselectAllBtn.active = !allDisabled;
        boolean hasMod = !ALL_MODS.equals(selectedMod);
        if (enableModBtn != null) enableModBtn.active = hasMod;
        if (disableModBtn != null) disableModBtn.active = hasMod;
    }

    void addOrEnable(String blockId) {
        for (OreEntry e : oreEntries) {
            if (e.blockId.equals(blockId)) {
                if (!e.enabled) { e.enabled = true; dirty = true; }
                applyFilter();
                return;
            }
        }
        ResourceLocation rl = ResourceLocation.parse(blockId);
        String modId = rl.getNamespace();
        boolean registered = CompactOreRegistry.isBaseBlockRegistered(blockId);
        oreEntries.add(0, new OreEntry(blockId, modId, true, registered));
        dirty = true;
        rebuildModList();
        applyFilter();
    }

    void disableOre(String blockId) {
        for (OreEntry e : oreEntries) {
            if (e.blockId.equals(blockId)) { e.enabled = false; dirty = true; applyFilter(); return; }
        }
    }

    boolean isOreEnabled(String blockId) {
        for (OreEntry e : oreEntries) { if (e.blockId.equals(blockId)) return e.enabled; }
        return false;
    }

    void refreshList() { applyFilter(); }

    private void addOreManually() {
        String text = addOreBox.getValue().trim();
        if (text.isEmpty()) return;
        if (!text.contains(":")) text = "minecraft:" + text;

        ResourceLocation rl = ResourceLocation.tryParse(text);
        if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) {
            setStatus(Component.translatable("gui.compactores.oreconfig.not_found").getString(), C_RED);
            return;
        }

        String finalId = text;
        for (OreEntry e : oreEntries) {
            if (e.blockId.equals(finalId)) {
                if (!e.enabled) {
                    e.enabled = true; dirty = true; applyFilter();
                    setStatus(Component.translatable("gui.compactores.oreconfig.enabled").getString(), C_GREEN);
                } else {
                    setStatus(Component.translatable("gui.compactores.oreconfig.already_exists").getString(), C_YELLOW);
                }
                addOreBox.setValue("");
                return;
            }
        }

        String modId = rl.getNamespace();
        boolean registered = CompactOreRegistry.isBaseBlockRegistered(finalId);
        oreEntries.add(0, new OreEntry(finalId, modId, true, registered));
        dirty = true;
        rebuildModList();
        applyFilter();
        addOreBox.setValue("");
        setStatus(Component.translatable("gui.compactores.oreconfig.added").getString(), C_GREEN);
    }

    private void saveAndApply() {
        Path configDir = FabricLoader.getInstance().getConfigDir().resolve("compactores");
        Map<String, List<OreEntry>> oresByMod = new LinkedHashMap<>();
        boolean needsRestart = false;

        for (OreEntry entry : oreEntries) {
            if (!entry.enabled) continue;
            oresByMod.computeIfAbsent(entry.modId, k -> new ArrayList<>()).add(entry);
            if (!entry.registered) needsRestart = true;
        }

        try {
            Files.createDirectories(configDir);
            Map<String, Map<String, String>> existingConfigs = readExistingConfigs(configDir);
            Set<String> writtenMods = new HashSet<>();

            for (var modEntry : oresByMod.entrySet()) {
                String modId = modEntry.getKey();
                List<OreEntry> ores = modEntry.getValue();
                writtenMods.add(modId);

                Path cfgFile = configDir.resolve(modId + ".toml");
                StringBuilder sb = new StringBuilder();
                sb.append("# Compact Ores Port - Configuration for ").append(modId).append("\n");
                sb.append("# Generated/updated by Ore Configuration screen\n\n");

                Map<String, String> localSettings = existingConfigs.get("!local:" + modId);
                if (localSettings != null && !localSettings.isEmpty()) {
                    sb.append("[\"!local\"]\n");
                    for (var kv : localSettings.entrySet()) {
                        sb.append(kv.getKey()).append(" = ").append(kv.getValue()).append('\n');
                    }
                    sb.append('\n');
                }

                for (OreEntry ore : ores) {
                    ResourceLocation rl = ResourceLocation.parse(ore.blockId);
                    String sectionId = rl.getNamespace().equals(modId)
                            ? ":" + rl.getPath() : ore.blockId;
                    sb.append("[\"").append(sectionId).append("\"]\n");
                    Map<String, String> existing = existingConfigs.get(ore.blockId);
                    if (existing != null) {
                        for (var kv : existing.entrySet()) {
                            sb.append(kv.getKey()).append(" = ").append(kv.getValue()).append('\n');
                        }
                    } else {
                        sb.append("oreTexture = \"").append(rl.getNamespace())
                                .append(":block/").append(rl.getPath()).append("\"\n");
                        sb.append("rockTexture = \"").append(guessRockTexture(rl)).append("\"\n");
                    }
                    sb.append('\n');
                }
                Files.writeString(cfgFile, sb.toString());
                LOGGER.info("Compact Ores Port: Saved config for {} ({} ores)", modId, ores.size());
            }

            try (DirectoryStream<Path> stream = Files.newDirectoryStream(configDir, "*.toml")) {
                for (Path file : stream) {
                    String fileName = file.getFileName().toString().replace(".toml", "");
                    if ("_global".equals(fileName)) continue;
                    if (!writtenMods.contains(fileName)) {
                        boolean wasManaged = false;
                        for (OreEntry e : oreEntries) {
                            if (e.modId.equals(fileName)) { wasManaged = true; break; }
                        }
                        if (wasManaged) {
                            Files.deleteIfExists(file);
                            LOGGER.info("Compact Ores Port: Removed config for {} (all ores disabled)", fileName);
                        }
                    }
                }
            }

            // Save disabled ores list so auto-discovery won't re-add them
            Set<String> disabledIds = new HashSet<>();
            for (OreEntry entry : oreEntries) {
                if (!entry.enabled) disabledIds.add(entry.blockId);
            }
            AutoDiscoveryCache.saveDisabledOres(disabledIds);
        } catch (Exception e) {
            LOGGER.error("Failed to save ore configs", e);
            setStatus(Component.translatable("gui.compactores.config.save_error").getString(), C_RED);
            return;
        }

        try {
            List<CompactOre> newOres = ConfigLoader.loadOres();

            // Merge auto-discovered ores from cache (respecting disabled list)
            Set<String> disabledOres = AutoDiscoveryCache.loadDisabledOres();
            List<AutoDiscoveryCache.OreEntry> cached = AutoDiscoveryCache.load();
            Map<String, Object> globals = ConfigLoader.loadGlobalSettings();
            Set<String> knownBaseIds = new HashSet<>();
            for (CompactOre ore : newOres) knownBaseIds.add(ore.getBaseBlockId());
            for (AutoDiscoveryCache.OreEntry entry : cached) {
                if (!knownBaseIds.contains(entry.blockId) && !disabledOres.contains(entry.blockId)) {
                    newOres.add(AutoDiscoveryCache.toCompactOre(entry, globals));
                    knownBaseIds.add(entry.blockId);
                }
            }

            CompactOres.hotReload(newOres);

            // Generate resources for ALL registered blocks (including disabled) so they don't lose textures
            List<CompactOre> allForResources = new ArrayList<>(newOres);
            Set<String> enabledBaseBlocks = new HashSet<>();
            for (CompactOre ore : newOres) enabledBaseBlocks.add(ore.getBaseBlockId());
            for (Block block : CompactOreRegistry.getAllBlocks().values()) {
                if (block instanceof CompactOreBlock cob) {
                    CompactOre oreData = cob.getOreData();
                    if (oreData != null && !enabledBaseBlocks.contains(oreData.getBaseBlockId())) {
                        allForResources.add(oreData);
                    }
                }
            }
            CompactOreResourceGen.generateResourcePack(allForResources);

            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                try { CompactOres.rebuildCreativeTab(); } catch (Exception ignored) {}
                mc.reloadResourcePacks().thenRun(() ->
                    mc.execute(() -> { try { CompactOres.rebuildCreativeTab(); } catch (Exception ignored) {} })
                );
            }

            dirty = false;
            if (needsRestart) {
                setStatus(Component.translatable("gui.compactores.oreconfig.saved_restart").getString(), C_YELLOW);
            } else {
                setStatus(Component.translatable("gui.compactores.oreconfig.saved_ok").getString(), C_GREEN);
            }
            sendSaveChatNotification(mc, needsRestart);
            buildOreEntries();
            applyFilter();
        } catch (Exception e) {
            LOGGER.error("Hot-reload failed", e);
            setStatus(Component.translatable("gui.compactores.config.reload_error").getString() + e.getMessage(), C_RED);
        }
    }

    private void sendSaveChatNotification(Minecraft mc, boolean needsRestart) {
        if (mc == null || mc.player == null) return;
        MutableComponent msg;
        if (needsRestart) {
            msg = Component.translatable("gui.compactores.chat.new_ores_restart")
                    .withStyle(ChatFormatting.YELLOW);
        } else {
            msg = Component.translatable("gui.compactores.chat.saved_applied")
                    .withStyle(ChatFormatting.GREEN);
        }
        mc.player.displayClientMessage(msg, false);

        MutableComponent reloadLink = Component.literal(" [/compactores reload]")
                .withStyle(style -> style
                        .withClickEvent(new ClickEvent.SuggestCommand("/compactores reload"))
                        .withHoverEvent(new HoverEvent.ShowText(
                                Component.translatable("gui.compactores.chat.reload_hint")))
                        .withColor(ChatFormatting.AQUA)
                        .withUnderlined(true));
        mc.player.displayClientMessage(reloadLink, false);
    }

    private Map<String, Map<String, String>> readExistingConfigs(Path configDir) {
        Map<String, Map<String, String>> result = new HashMap<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(configDir, "*.toml")) {
            for (Path file : stream) {
                String fileName = file.getFileName().toString().replace(".toml", "");
                if ("_global".equals(fileName)) continue;
                try {
                    List<String> lines = Files.readAllLines(file);
                    String currentSection = null;
                    for (String line : lines) {
                        line = line.trim();
                        if (line.startsWith("[")) {
                            String raw = line.replaceAll("[\\[\\]\"]", "");
                            if (raw.equals("!local")) {
                                currentSection = "!local:" + fileName;
                                result.putIfAbsent(currentSection, new LinkedHashMap<>());
                            } else if (raw.startsWith("!")) {
                                currentSection = null;
                            } else {
                                currentSection = raw;
                                if (currentSection.startsWith(":")) currentSection = fileName + currentSection;
                                else if (!currentSection.contains(":")) currentSection = "minecraft:" + currentSection;
                                result.putIfAbsent(currentSection, new LinkedHashMap<>());
                            }
                        } else if (currentSection != null && line.contains("=") && !line.startsWith("#")) {
                            int eq = line.indexOf('=');
                            result.get(currentSection).put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                        }
                    }
                } catch (IOException e) { LOGGER.warn("Failed to read {}", file, e); }
            }
        } catch (IOException e) { LOGGER.warn("Failed to scan config dir", e); }
        return result;
    }

    static boolean isLikelyOre(Block block, ResourceLocation blockId) {
        return ModdedOreScanner.isLikelyOre(block, blockId);
    }

    static String guessRockTexture(ResourceLocation blockId) {
        return ModdedOreScanner.guessRockTexture(blockId);
    }

    void setStatus(String msg, int color) {
        statusMessage = msg;
        statusColor = color;
        statusFadeTime = System.currentTimeMillis() + 5000;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean recent) {
        double mx = event.x(), my = event.y();
        if (modDropdownOpen) {
            int itemH = 14;
            int maxVisible = getDropdownMaxVisible();
            int ddHeight = maxVisible * itemH + 4;

            if (mx >= dropdownX && mx < dropdownX + dropdownW && my >= dropdownY && my < dropdownY + ddHeight) {
                int idx = (int) ((my - dropdownY - 2) / itemH) + dropdownScrollOffset;
                if (idx >= dropdownScrollOffset && idx < Math.min(dropdownItems.size(), dropdownScrollOffset + maxVisible)) {
                    selectModFromDropdown(dropdownItems.get(idx));
                    return true;
                }
            }
            // Click outside dropdown closes it
            modDropdownOpen = false;
            return true;
        }
        return super.mouseClicked(event, recent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modDropdownOpen) {
            int itemH = 14;
            int maxVisible = getDropdownMaxVisible();
            int ddHeight = maxVisible * itemH + 4;
            if (mouseX >= dropdownX && mouseX < dropdownX + dropdownW
                    && mouseY >= dropdownY && mouseY < dropdownY + ddHeight) {
                dropdownScrollOffset -= (int) verticalAmount;
                int maxScroll = Math.max(0, dropdownItems.size() - maxVisible);
                dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxScroll));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.setScreen(parentScreen);
    }

    static class OreEntry {
        final String blockId;
        final String modId;
        boolean enabled;
        final boolean registered;

        OreEntry(String blockId, String modId, boolean enabled, boolean registered) {
            this.blockId = blockId;
            this.modId = modId;
            this.enabled = enabled;
            this.registered = registered;
        }
    }

    @Environment(EnvType.CLIENT)
    private class OreListWidget extends ObjectSelectionList<OreListWidget.OreRow> {
        private final int centerX;

        public OreListWidget(Minecraft mc, int w, int top, int bot, int itemH, int cx) {
            super(mc, w, bot - top, top, itemH);
            this.centerX = cx;
            refreshEntries();
        }

        void refreshEntries() {
            this.clearEntries();
            String lastMod = null;
            for (OreEntry entry : filteredEntries) {
                if (!entry.modId.equals(lastMod)) {
                    this.addEntry(new OreRow(null, entry.modId));
                    lastMod = entry.modId;
                }
                if (!collapsedMods.contains(entry.modId)) {
                    this.addEntry(new OreRow(entry, null));
                }
            }
        }

        @Override
        public int getRowWidth() { return Math.min(390, this.width - 20); }

        @Environment(EnvType.CLIENT)
        private class OreRow extends ObjectSelectionList.Entry<OreRow> {
            private final OreEntry entry;
            private final String modHeader;
            private final ItemStack icon;
            private final Component blockName;

            OreRow(OreEntry entry, String modHeader) {
                this.entry = entry;
                this.modHeader = modHeader;
                if (entry != null) {
                    Block block = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(entry.blockId)).orElse(null);
                    if (block != null) {
                        this.icon = new ItemStack(block);
                        this.blockName = block.getName();
                    } else {
                        this.icon = ItemStack.EMPTY;
                        this.blockName = Component.literal(entry.blockId);
                    }
                } else {
                    this.icon = ItemStack.EMPTY;
                    this.blockName = Component.empty();
                }
            }

            @Override
            public void renderContent(GuiGraphics guiGraphics, int mx, int my, boolean hov, float pt) {
                int top = this.getContentY();
                int left = this.getContentX();
                int width = this.getContentWidth();
                int height = this.getContentHeight();
                int idx = OreListWidget.this.children().indexOf(this);

                if (entry == null && modHeader != null) {
                    guiGraphics.fill(left, top, left + width, top + height, 0x30FFAA00);
                    guiGraphics.fill(left, top + height - 1, left + width, top + height, 0x40FFAA00);

                    int modTotal = 0, modEnabled = 0;
                    for (OreEntry e : oreEntries) {
                        if (e.modId.equals(modHeader)) { modTotal++; if (e.enabled) modEnabled++; }
                    }
                    boolean collapsed = collapsedMods.contains(modHeader);
                    String arrow = collapsed ? "\u25B6" : "\u25BC";
                    String label = arrow + " " + modHeader + "  (" + modEnabled + "/" + modTotal + ")";
                    guiGraphics.drawString(font,
                            Component.literal(label).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                            left + 4, top + (height - 8) / 2, C_GOLD);
                    return;
                }

                if (entry == null) return;

                int bg = hov ? 0x40FFFFFF : (entry.enabled
                        ? 0x20005500 : (idx % 2 == 0 ? 0x12FFFFFF : 0x08FFFFFF));
                guiGraphics.fill(left, top, left + width, top + height, bg);

                int accentColor = entry.enabled ? 0xC055FF55 : 0x60FF5555;
                guiGraphics.fill(left, top, left + 2, top + height, accentColor);

                String toggle = entry.enabled ? "\u2714" : "\u2718";
                int toggleColor = entry.enabled ? 0xFF55FF55 : 0xFFFF5555;
                guiGraphics.drawString(font, toggle, left + 4, top + 7, toggleColor);

                int iconX = left + 16;
                int iconY = top + 4;
                if (!icon.isEmpty()) {
                    guiGraphics.renderItem(icon, iconX, iconY);
                }

                int textX = iconX + 20;
                Component nameComp = blockName.copy().withStyle(
                        entry.enabled ? ChatFormatting.WHITE : ChatFormatting.GRAY);
                guiGraphics.drawString(font, nameComp, textX, top + 2, C_WHITE);

                String shortId = entry.blockId;
                if (shortId.startsWith("minecraft:")) shortId = shortId.substring(10);

                CompactOre oreData = CompactOreRegistry.getOreByBaseBlock(entry.blockId);
                String infoLine = shortId;
                if (oreData != null) {
                    int pct = Math.round(oreData.getSpawnProbability() * 100);
                    infoLine += "  \u00d7" + oreData.getMinRolls() + "-" + oreData.getMaxRolls()
                              + "  " + pct + "%";
                }
                guiGraphics.drawString(font, Component.literal(infoLine)
                        .withStyle(ChatFormatting.DARK_GRAY), textX, top + 13, 0xFF666666);

                if (!entry.registered && entry.enabled) {
                    guiGraphics.drawString(font, "\u26A0", left + width - 12, top + 7, 0xFFFFFF55);
                }

                String modBadge = "[" + entry.modId + "]";
                int modW = font.width(modBadge);
                int modX = left + width - modW - ((!entry.registered && entry.enabled) ? 16 : 2);
                guiGraphics.drawString(font, modBadge, modX, top + 2, 0xFF557755);

                if (hov && mx >= left && mx <= left + width && my >= top && my <= top + height) {
                    List<Component> tooltipLines = new java.util.ArrayList<>();
                    tooltipLines.add(blockName.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                    tooltipLines.add(Component.literal(entry.blockId).withStyle(ChatFormatting.GRAY));
                    tooltipLines.add(Component.translatable("gui.compactores.oreconfig.tooltip.mod_label", entry.modId)
                            .withStyle(ChatFormatting.DARK_AQUA));
                    tooltipLines.add(Component.empty());

                    if (oreData != null) {
                        tooltipLines.add(Component.translatable("item.compactores.tooltip.drops",
                                oreData.getMinRolls(), oreData.getMaxRolls()).withStyle(ChatFormatting.GOLD));
                        int pctChance = Math.round(oreData.getSpawnProbability() * 100);
                        tooltipLines.add(Component.translatable("item.compactores.tooltip.spawn_chance",
                                pctChance + "%").withStyle(ChatFormatting.GREEN));
                    }

                    if (entry.enabled) {
                        tooltipLines.add(Component.translatable("gui.compactores.oreconfig.tooltip.row_enabled")
                                .withStyle(ChatFormatting.GREEN));
                    } else {
                        tooltipLines.add(Component.translatable("gui.compactores.oreconfig.tooltip.row_disabled")
                                .withStyle(ChatFormatting.RED));
                    }
                    if (!entry.registered && entry.enabled) {
                        tooltipLines.add(Component.translatable("gui.compactores.oreconfig.tooltip.row_restart")
                                .withStyle(ChatFormatting.YELLOW));
                    }
                    tooltipLines.add(Component.translatable("gui.compactores.oreconfig.tooltip.row_click")
                            .withStyle(ChatFormatting.DARK_GRAY));
                    OreConfigScreen.this.pendingListTooltip = tooltipLines;
                    OreConfigScreen.this.pendingTipX = mx;
                    OreConfigScreen.this.pendingTipY = my;
                }
            }

            @Override
            public boolean mouseClicked(MouseButtonEvent event, boolean recent) {
                int btn = event.button();
                if (btn == 0 && entry == null && modHeader != null) {
                    // Toggle collapse
                    if (collapsedMods.contains(modHeader)) {
                        collapsedMods.remove(modHeader);
                    } else {
                        collapsedMods.add(modHeader);
                    }
                    if (oreList != null) oreList.refreshEntries();
                    return true;
                }
                if (btn == 0 && entry != null) {
                    entry.enabled = !entry.enabled;
                    dirty = true;
                    updateSelectionButtons();
                    return true;
                }
                return false;
            }

            @Override
            public Component getNarration() {
                return entry != null ? blockName : Component.literal(modHeader != null ? modHeader : "");
            }
        }
    }
}
