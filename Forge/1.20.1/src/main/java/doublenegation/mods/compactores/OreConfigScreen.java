package doublenegation.mods.compactores;

import doublenegation.mods.compactores.config.CompactOresConfigScreen;
import doublenegation.mods.compactores.config.ConfigLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.stream.Collectors;

@OnlyIn(Dist.CLIENT)
public class OreConfigScreen extends Screen {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int C_GOLD   = 0xFFAA00;
    private static final int C_GREEN  = 0x55FF55;
    private static final int C_RED    = 0xFF5555;
    private static final int C_GRAY   = 0xAAAAAA;
    private static final int C_WHITE  = 0xFFFFFF;
    private static final int C_YELLOW = 0xFFFF55;

    private static final String ALL_MODS = "__all__";
    private static boolean welcomeShown = false;

    private final Screen parentScreen;

    final List<OreEntry> oreEntries = new ArrayList<>();
    private final List<OreEntry> filteredEntries = new ArrayList<>();
    private final List<String> modList = new ArrayList<>();

    private OreListWidget oreList;
    private EditBox addOreBox;
    private EditBox searchBox;
    private Button addBtn, browseBtn, saveBtn;
    private ModernButton selectAllBtn, deselectAllBtn;
    private Button modFilterBtn;
    private ModernButton enableModBtn, disableModBtn;
    private ModernButton oresTabBtn, settingsTabBtn;
    private int panelLeft, panelTop, panelW, panelH, listTop, listBottom, toolbarY, quickY, addY;
    private int footerTop, footerHeight, footerButtonY, footerCenterY;
    private boolean compactLayout;

    private String selectedMod = ALL_MODS;
    private String searchText = "";
    private boolean modDropdownOpen = false;
    private int dropdownX, dropdownY, dropdownW;
    private int dropdownScroll;
    private final List<String> dropdownItems = new ArrayList<>();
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

    void buildOreEntries() {
        oreEntries.clear();

        Set<String> enabledIds = new HashSet<>();
        for (CompactOre ore : CompactOreRegistry.getAllOres()) {
            enabledIds.add(ore.getBaseBlockId());
        }

        Set<String> seen = new HashSet<>();
        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            String modId = blockId.getNamespace();
            String fullId = blockId.toString();

            if (CompactOres.MOD_ID.equals(modId)) continue;
            if (seen.contains(fullId)) continue;
            if (!isLikelyOre(block, blockId) && !enabledIds.contains(fullId)) continue;

            seen.add(fullId);
            boolean enabled = enabledIds.contains(fullId);
            boolean registered = CompactOreRegistry.getOreByBaseBlock(fullId) != null;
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
                Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(e.blockId));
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
        panelW = Math.min(700, this.width - 24);
        panelH = this.height - 20;
        compactLayout = this.height < 340;
        panelLeft = cx - panelW / 2;
        panelTop = 10;
        calculateFooter(panelTop, panelH);
        int contentLeft = panelLeft + 14;
        int contentW = panelW - 28;
        int btnH = 20;

        int tabW = 88;
        int tabH = 18;
        int tabY = panelTop + 12;
        int settingsX = contentLeft + contentW - tabW;
        int oresX = settingsX - 4 - tabW;

        oresTabBtn = addRenderableWidget(new ModernButton(oresX, tabY, tabW, tabH,
                Component.translatable("gui.compactores.ui.ores"), b -> {}, ModernButton.Style.GHOST)
                .selected(true));
        settingsTabBtn = addRenderableWidget(new ModernButton(settingsX, tabY, tabW, tabH,
                Component.translatable("gui.compactores.ui.settings"), b -> openSettings(),
                ModernButton.Style.GHOST));

        toolbarY = panelTop + (compactLayout ? 40 : 48);
        int filterW = Math.min(160, contentW / 3);
        int browseW = 88;
        int searchW = contentW - filterW - browseW - 16;

        modFilterBtn = addRenderableWidget(new ModernButton(contentLeft, toolbarY, filterW, btnH,
                getModFilterLabel(), b -> toggleDropdown(), ModernButton.Style.SECONDARY));
        dropdownX = contentLeft;
        dropdownY = toolbarY + btnH;
        dropdownW = filterW;

        searchBox = new CenteredEditBox(this.font, contentLeft + filterW + 8, toolbarY, searchW, btnH,
                Component.translatable("gui.compactores.oreconfig.search"));
        searchBox.setMaxLength(100);
        searchBox.setValue(searchText);
        searchBox.setBordered(false);
        searchBox.setTextColor(CompactUi.TEXT);
        searchBox.setHint(Component.translatable("gui.compactores.oreconfig.search").withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setResponder(text -> { searchText = text; applyFilter(); });
        addRenderableWidget(searchBox);

        browseBtn = addRenderableWidget(new ModernButton(contentLeft + contentW - browseW, toolbarY, browseW, btnH,
                Component.translatable("gui.compactores.oreconfig.browse_btn"), b -> openBrowser(),
                ModernButton.Style.SECONDARY));

        quickY = toolbarY + (compactLayout ? 0 : 28);
        int quickW = (contentW - 18) / 4;
        selectAllBtn = addRenderableWidget(new ModernButton(contentLeft, quickY, quickW, btnH,
                Component.translatable("gui.compactores.oreconfig.select_all"),
                b -> { for (OreEntry e : filteredEntries) e.enabled = true; dirty = true; applyFilter(); updateSelectionButtons(); },
                ModernButton.Style.GHOST));
        deselectAllBtn = addRenderableWidget(new ModernButton(contentLeft + quickW + 6, quickY, quickW, btnH,
                Component.translatable("gui.compactores.oreconfig.deselect_all"),
                b -> { for (OreEntry e : filteredEntries) e.enabled = false; dirty = true; applyFilter(); updateSelectionButtons(); },
                ModernButton.Style.GHOST));
        enableModBtn = addRenderableWidget(new ModernButton(contentLeft + (quickW + 6) * 2, quickY, quickW, btnH,
                Component.translatable("gui.compactores.oreconfig.enable_mod"), b -> toggleModOres(true),
                ModernButton.Style.GHOST));
        disableModBtn = addRenderableWidget(new ModernButton(contentLeft + (quickW + 6) * 3, quickY, quickW, btnH,
                Component.translatable("gui.compactores.oreconfig.disable_mod"), b -> toggleModOres(false),
                ModernButton.Style.GHOST));
        if (compactLayout) {
            selectAllBtn.visible = false;
            deselectAllBtn.visible = false;
            enableModBtn.visible = false;
            disableModBtn.visible = false;
        }
        updateSelectionButtons();

        addY = footerTop - btnH - 12;
        listTop = compactLayout ? toolbarY + 28 : quickY + 28;
        listBottom = addY - 16;
        if (listBottom > listTop + 24) {
            oreList = new OreListWidget(this.minecraft, this.width, listTop, listBottom, 30, cx);
            addRenderableWidget(oreList);
        }

        int addBtnW = 90;
        int boxW = contentW - addBtnW - 8;
        addOreBox = new CenteredEditBox(this.font, contentLeft, addY, boxW, btnH,
                Component.translatable("gui.compactores.oreconfig.add_hint"));
        addOreBox.setBordered(false);
        addOreBox.setTextColor(CompactUi.TEXT);
        addOreBox.setHint(Component.translatable("gui.compactores.oreconfig.add_hint").withStyle(ChatFormatting.DARK_GRAY));
        addOreBox.setMaxLength(200);
        addRenderableWidget(addOreBox);

        addBtn = addRenderableWidget(new ModernButton(contentLeft + boxW + 8, addY, addBtnW, btnH,
                Component.translatable("gui.compactores.oreconfig.add_btn"), b -> addOreManually(),
                ModernButton.Style.SECONDARY));

        int saveW = 180;
        int backW = 92;
        saveBtn = addRenderableWidget(new ModernButton(contentLeft + contentW - saveW, footerButtonY, saveW, btnH,
                Component.translatable("gui.compactores.oreconfig.save"), b -> saveAndApply(),
                ModernButton.Style.PRIMARY));
        addRenderableWidget(new ModernButton(contentLeft + contentW - saveW - 6 - backW, footerButtonY, backW, btnH,
                CommonComponents.GUI_BACK, b -> onClose(), ModernButton.Style.SECONDARY));
    }
    private void calculateFooter(int top, int height) {
        footerHeight = 46;
        int panelBottom = top + height;
        footerTop = panelBottom - footerHeight;
        footerCenterY = footerTop + footerHeight / 2;
        footerButtonY = CompactUi.centeredInFooter(footerTop, footerHeight, 20);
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
            if (targetMod == null || e.modId.equals(targetMod)) { e.enabled = enable; e.touched = true; }
        }
        dirty = true;
        applyFilter();
        updateSelectionButtons();
    }

    @Override
    public void render(GuiGraphics gfx, int mx, int my, float pt) {
        int cx = this.width / 2;
        int contentLeft = panelLeft + 14;
        int contentW = panelW - 28;

        // Menu: vanilla dirt texture. In-world: keep the world visible with
        // a subtle dark tint. 1.20.1 has no native background-blur API.
        if (this.minecraft != null && this.minecraft.level == null) this.renderDirtBackground(gfx);
        CompactUi.backgroundSubtle(gfx, this.width, this.height);
        CompactUi.panel(gfx, panelLeft, panelTop, panelW, panelH);

        gfx.drawString(this.font, Component.literal("COMPACT ORES").withStyle(ChatFormatting.BOLD),
                contentLeft, panelTop + 12, CompactUi.ACCENT, false);
        gfx.drawString(this.font,
                Component.translatable("gui.compactores.oreconfig.title"),
                contentLeft, panelTop + 25, CompactUi.TEXT, false);

        // Search/filter fields sit on a custom surface; EditBox itself is borderless.
        if (searchBox != null) {
            CompactUi.field(gfx, searchBox.getX() - 2, searchBox.getY() - 2,
                    searchBox.getWidth() + 4, searchBox.getHeight() + 4, searchBox.isFocused());
        }
        if (addOreBox != null) {
            CompactUi.field(gfx, addOreBox.getX() - 2, addOreBox.getY() - 2,
                    addOreBox.getWidth() + 4, addOreBox.getHeight() + 4, addOreBox.isFocused());
        }
        if (oreList != null) {
            CompactUi.card(gfx, panelLeft + 8, listTop - 4,
                    panelW - 16, Math.max(24, listBottom - listTop + 8));
        } else {
            CompactUi.card(gfx, contentLeft, listTop, contentW, 84);
            gfx.drawCenteredString(this.font,
                    Component.translatable("gui.compactores.ui.empty"),
                    cx, listTop + 28, CompactUi.MUTED);
            gfx.drawCenteredString(this.font,
                    Component.translatable("gui.compactores.ui.empty_hint"),
                    cx, listTop + 44, CompactUi.MUTED);
        }

        CompactUi.divider(gfx, contentLeft, footerTop, contentW, CompactUi.BORDER_SOFT);

        if (!statusMessage.isEmpty()) {
            long now = System.currentTimeMillis();
            if (now < statusFadeTime) {
                float ratio = Math.min(1f, (statusFadeTime - now) / 4000f);
                int alpha = (int) (ratio * 255) << 24;
                gfx.drawString(this.font, statusMessage, contentLeft, footerCenterY - this.font.lineHeight / 2,
                        alpha | (statusColor & 0xFFFFFF), false);
            } else {
                statusMessage = "";
            }
        }

        int totalEnabled = 0, filteredEnabled = 0;
        for (OreEntry e : oreEntries) if (e.enabled) totalEnabled++;
        for (OreEntry e : filteredEntries) if (e.enabled) filteredEnabled++;
        String counts = Component.translatable("gui.compactores.oreconfig.subtitle_count",
                totalEnabled, oreEntries.size()).getString();
        if (!statusMessage.isEmpty()) {
            counts = "";
        }
        if (!counts.isEmpty()) {
            gfx.drawString(this.font, counts, contentLeft, footerCenterY - this.font.lineHeight / 2,
                    CompactUi.MUTED, false);
        }

        if (dirty && statusMessage.isEmpty()) {
            int chipW = this.font.width(Component.translatable("gui.compactores.config.unsaved")) + 12;
            CompactUi.roundedRect(gfx, contentLeft + (counts.isEmpty() ? 0 : this.font.width(counts) + 10),
                    footerCenterY - 7, chipW, 14, 0x30FFD166);
            gfx.drawString(this.font,
                    Component.translatable("gui.compactores.config.unsaved"),
                    contentLeft + (counts.isEmpty() ? 0 : this.font.width(counts) + 10) + 6,
                    footerCenterY - 4, CompactUi.WARNING, false);
        }

        pendingListTooltip = null;
        super.render(gfx, mx, my, pt);

        if (pendingListTooltip != null && !modDropdownOpen) {
            gfx.renderTooltip(font, pendingListTooltip, Optional.empty(), pendingTipX, pendingTipY);
        }

        renderButtonTooltip(gfx, addBtn, "gui.compactores.oreconfig.tooltip.add", mx, my);
        renderButtonTooltip(gfx, browseBtn, "gui.compactores.oreconfig.tooltip.browse", mx, my);
        renderButtonTooltip(gfx, saveBtn, "gui.compactores.oreconfig.tooltip.save", mx, my);
        if (!modDropdownOpen) {
            renderButtonTooltip(gfx, modFilterBtn, "gui.compactores.oreconfig.tooltip.mod_filter", mx, my);
            renderButtonTooltip(gfx, enableModBtn, "gui.compactores.oreconfig.tooltip.enable_mod", mx, my);
            renderButtonTooltip(gfx, disableModBtn, "gui.compactores.oreconfig.tooltip.disable_mod", mx, my);
        }

        if (modDropdownOpen) {
            gfx.pose().pushPose();
            gfx.pose().translate(0, 0, 400);
            renderModDropdown(gfx, mx, my);
            gfx.pose().popPose();
        }
    }
    private void renderModDropdown(GuiGraphics gfx, int mx, int my) {
        int itemH = 16;
        int maxVisible = Math.max(1, Math.min(dropdownItems.size(), (this.height - dropdownY - 20) / itemH));
        int maxScroll = Math.max(0, dropdownItems.size() - maxVisible);
        dropdownScroll = Math.max(0, Math.min(dropdownScroll, maxScroll));
        int ddHeight = maxVisible * itemH + 8;

        gfx.fill(dropdownX + 3, dropdownY + 3, dropdownX + dropdownW + 3, dropdownY + ddHeight + 3, 0x60000000);
        CompactUi.roundedRect(gfx, dropdownX, dropdownY, dropdownW, ddHeight, CompactUi.PANEL_SOFT);
        CompactUi.border(gfx, dropdownX, dropdownY, dropdownWidth(), ddHeight, CompactUi.BORDER);

        for (int i = 0; i < maxVisible; i++) {
            int itemIndex = i + dropdownScroll;
            if (itemIndex >= dropdownItems.size()) break;
            String mod = dropdownItems.get(itemIndex);
            int iy = dropdownY + 4 + i * itemH;
            boolean hov = mx >= dropdownX && mx < dropdownX + dropdownW && my >= iy && my < iy + itemH;
            boolean isSel = mod.equals(selectedMod);
            if (hov) {
                CompactUi.roundedRect(gfx, dropdownX + 3, iy, dropdownW - 6, itemH - 2,
                        isSel ? CompactUi.ACCENT_SOFT : 0x30FFFFFF);
            }
            String display;
            if (ALL_MODS.equals(mod)) {
                display = Component.translatable("gui.compactores.oreconfig.all_mods_plain").getString();
            } else {
                int cnt = 0;
                for (OreEntry e : oreEntries) if (e.modId.equals(mod)) cnt++;
                display = mod + "  (" + cnt + ")";
            }
            int maxTxtW = dropdownW - 18;
            if (font.width(display) > maxTxtW) {
                while (display.length() > 3 && font.width(display + "...") > maxTxtW) {
                    display = display.substring(0, display.length() - 1);
                }
                display += "...";
            }
            int color = isSel ? CompactUi.ACCENT : (hov ? CompactUi.TEXT : CompactUi.TEXT_SOFT);
            gfx.drawString(font, (isSel ? "\u25B6 " : "   ") + display,
                    dropdownX + 7, iy + 4, color, false);
        }

        if (maxScroll > 0) {
            int trackTop = dropdownY + 6;
            int trackH = ddHeight - 12;
            int barH = Math.max(10, trackH * maxVisible / dropdownItems.size());
            int barY = trackTop + (trackH - barH) * dropdownScroll / maxScroll;
            gfx.fill(dropdownX + dropdownW - 4, trackTop, dropdownX + dropdownW - 2, trackTop + trackH, 0x40151A26);
            gfx.fill(dropdownX + dropdownW - 4, barY, dropdownX + dropdownW - 2, barY + barH, CompactUi.ACCENT);
        }
    }

    private int dropdownWidth() {
        return dropdownW;
    }
    private void renderButtonTooltip(GuiGraphics gfx, Button btn, String langKey, int mx, int my) {
        if (btn != null && btn.isMouseOver(mx, my)) {
            String raw = Component.translatable(langKey).getString().replace("\\n", "\n");
            List<Component> lines = new java.util.ArrayList<>();
            for (String line : raw.split("\n")) lines.add(Component.literal(line));
            gfx.renderTooltip(font, lines, Optional.empty(), mx, my);
        }
    }

    private void openBrowser() {
        if (this.minecraft != null) this.minecraft.setScreen(new OreBrowserScreen(this));
    }

    private void openSettings() {
        if (this.minecraft != null) this.minecraft.setScreen(new CompactOresConfigScreen(this.parentScreen));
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
        ResourceLocation rl = ResourceLocation.tryParse(blockId);
        if (rl == null) return;
        String modId = rl.getNamespace();
        boolean registered = CompactOreRegistry.getOreByBaseBlock(blockId) != null;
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

    java.util.Set<String> getEnabledOreIds() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (OreEntry e : oreEntries) {
            if (e.enabled) ids.add(e.blockId);
        }
        return ids;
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
        if (rl == null || !ForgeRegistries.BLOCKS.containsKey(rl)) {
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
        boolean registered = CompactOreRegistry.getOreByBaseBlock(finalId) != null;
        oreEntries.add(0, new OreEntry(finalId, modId, true, registered));
        dirty = true;
        rebuildModList();
        applyFilter();
        addOreBox.setValue("");
        setStatus(Component.translatable("gui.compactores.oreconfig.added").getString(), C_GREEN);
    }

    private static void writeTomlAtomically(Path target, String content) throws IOException {
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, target.getFileName().toString() + ".", ".tmp");
        try {
            Files.writeString(temp, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
    private void saveAndApply() {
        Path configDir = FMLPaths.CONFIGDIR.get().resolve("compactores");
        Map<String, List<OreEntry>> oresByMod = new LinkedHashMap<>();
        Set<String> disabledIds = new LinkedHashSet<>();
        boolean needsRestart = false;

        for (OreEntry entry : oreEntries) {
            if (!entry.enabled) {
                // Persist only explicit user decisions. A merely unregistered
                // auto-discovered ore must not become permanently disabled.
                if (entry.initiallyEnabled || entry.initiallyDisabled || entry.touched) {
                    disabledIds.add(entry.blockId);
                }
                continue;
            }
            oresByMod.computeIfAbsent(entry.modId, k -> new ArrayList<>()).add(entry);
            if (!entry.registered) needsRestart = true;
        }

        try {
            Files.createDirectories(configDir);

            for (var modEntry : oresByMod.entrySet()) {
                String modId = modEntry.getKey();
                List<OreEntry> ores = modEntry.getValue();
                Path cfgFile = configDir.resolve(modId + ".toml");

                try {
                    String existing = Files.exists(cfgFile) ? Files.readString(cfgFile) : null;
                    if (existing == null) {
                        // Brand-new mod config; there is nothing older to preserve.
                        StringBuilder sb = new StringBuilder();
                        sb.append("# Compact Ores Port - Configuration for ").append(modId).append('\n');
                        sb.append("# Managed by the in-game Ore Configuration screen\n\n");
                        for (OreEntry ore : ores) appendOreSection(sb, ore, modId);
                        writeTomlAtomically(cfgFile, sb.toString());
                        LOGGER.info("Compact Ores Port: Created config for {} ({} ores)", modId, ores.size());
                    } else {
                        // Edit in place. Every existing line is preserved verbatim
                        // (comments, unknown keys, ["!global"], ["!local"], custom
                        // sections, formatting) and we only append ore sections the
                        // UI newly enabled that are not already present.
                        Set<String> present = collectOreSectionIds(existing, modId);
                        List<OreEntry> missing = new ArrayList<>();
                        for (OreEntry ore : ores) {
                            if (!present.contains(ore.blockId)) missing.add(ore);
                        }
                        if (!missing.isEmpty()) {
                            StringBuilder sb = new StringBuilder(existing);
                            if (!existing.isEmpty() && !existing.endsWith("\n")) sb.append('\n');
                            if (!existing.isBlank()) sb.append('\n');
                            for (OreEntry ore : missing) appendOreSection(sb, ore, modId);
                            writeTomlAtomically(cfgFile, sb.toString());
                            LOGGER.info("Compact Ores Port: Added {} ore(s) to {} config", missing.size(), modId);
                        }
                    }
                } catch (IOException e) {
                    LOGGER.warn("Compact Ores Port: Failed to update config for {}: {}", modId, e.toString());
                }
            }

            // Mod TOML files are intentionally never deleted here. Disabling an ore
            // is recorded in the disabled list below, so custom per-ore settings and
            // ["!global"]/["!local"] sections survive, and a mod's file is kept intact
            // even when all of its ores have been disabled.

            // Persist the denylist before hot-reloading. Without this the
            // cache/JAR/registry scanners re-add disabled ores on restart.
            if (!AutoDiscoveryCache.saveDisabled(disabledIds)) {
                throw new IOException("Could not persist disabled-ore list");
            }

            // Refresh the live runtime state immediately. Existing CompactOreBlock
            // instances now refuse drops/harvest for newly disabled base blocks,
            // and re-enabled blocks resume without a game restart.
            CompactOreState.reload();
            CompactOreRegistry.setSuppressedBaseIds(disabledIds);
        } catch (Exception e) {
            LOGGER.error("Failed to save ore configs", e);
            setStatus(Component.translatable("gui.compactores.config.save_error").getString(), C_RED);
            return;
        }

        try {
            List<CompactOre> newOres = ConfigLoader.loadOres();
            CompactOres.hotReload(newOres);
            CompactOreResourceGen.generateResourcePack(newOres);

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
        if (needsRestart) {
            MutableComponent msg = Component.translatable("gui.compactores.chat.new_ores_restart")
                    .withStyle(ChatFormatting.YELLOW);
            msg.append(buildReloadLink());
            mc.player.sendSystemMessage(msg);
        } else {
            mc.player.sendSystemMessage(
                    Component.translatable("gui.compactores.chat.saved_applied").withStyle(ChatFormatting.GREEN));
        }
    }

    private static MutableComponent buildReloadLink() {
        return Component.literal(" [/compactores reload]")
                .withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/compactores reload"))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.translatable("gui.compactores.chat.reload_hint"))));
    }

    /**
     * Append a fresh ore section (with default textures) to a config buffer.
     * Used only for ores the UI just enabled that are not yet in the file.
     */
    private void appendOreSection(StringBuilder sb, OreEntry ore, String modId) {
        ResourceLocation rl = ResourceLocation.tryParse(ore.blockId);
        if (rl == null) {
            LOGGER.warn("Skipping ore with invalid resource location while saving: {}", ore.blockId);
            return;
        }
        String sectionId = rl.getNamespace().equals(modId)
                ? ":" + rl.getPath() : ore.blockId;
        sb.append("[\"").append(sectionId).append("\"]\n");
        sb.append("oreTexture = \"").append(rl.getNamespace())
                .append(":block/").append(rl.getPath()).append("\"\n");
        sb.append("rockTexture = \"").append(guessRockTexture(rl)).append("\"\n");
        sb.append('\n');
    }

    /**
     * Collect the canonical ore IDs whose sections already exist in a config
     * file, resolving the same way ConfigFile does (:path, path, mod:path).
     * Used to avoid duplicating sections that are already present.
     */
    private static Set<String> collectOreSectionIds(String content, String fileName) {
        Set<String> ids = new HashSet<>();
        if (content == null || content.isEmpty()) return ids;
        for (String rawLine : content.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (!line.startsWith("[") || line.startsWith("[[")) continue;
            int end = line.indexOf(']');
            if (end < 0) continue;
            String name = line.substring(1, end).trim();
            if (name.length() >= 2 && name.startsWith("\"") && name.endsWith("\"")) {
                name = name.substring(1, name.length() - 1);
            }
            if (name.isEmpty() || name.startsWith("!")) continue;
            String resolved;
            if (name.startsWith(":")) resolved = fileName + name;
            else if (!name.contains(":")) resolved = "minecraft:" + name;
            else resolved = name;
            ids.add(resolved);
        }
        return ids;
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
    public boolean mouseClicked(double mx, double my, int button) {
        if (modDropdownOpen) {
            int itemH = 16;
            int maxVisible = Math.min(dropdownItems.size(), (this.height - dropdownY - 20) / itemH);
            int ddHeight = maxVisible * itemH + 4;

            if (mx >= dropdownX && mx < dropdownX + dropdownW && my >= dropdownY && my < dropdownY + ddHeight) {
                int idx = (int) ((my - dropdownY - 2) / itemH);
                if (idx >= 0 && idx < maxVisible) {
                    selectModFromDropdown(dropdownItems.get(idx));
                    return true;
                }
            }
            // Click outside dropdown closes it
            modDropdownOpen = false;
            return true;
        }
        return super.mouseClicked(mx, my, button);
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
        final boolean initiallyEnabled;
        final boolean initiallyDisabled;
        boolean touched;
        float toggleAnimation;

        OreEntry(String blockId, String modId, boolean enabled, boolean registered) {
            this.blockId = blockId;
            this.modId = modId;
            this.enabled = enabled;
            this.registered = registered;
            this.initiallyEnabled = enabled;
            this.initiallyDisabled = CompactOreState.getDisabledBaseBlockIds().contains(blockId);
            this.toggleAnimation = enabled ? 1f : 0f;
        }
    }

    @OnlyIn(Dist.CLIENT)
    private class OreListWidget extends ObjectSelectionList<OreListWidget.OreRow> {
        private final int centerX;

        public OreListWidget(Minecraft mc, int w, int top, int bot, int itemH, int cx) {
            super(mc, w, bot, top, bot, itemH);
            this.centerX = cx;
            this.setRenderBackground(false);
            this.setRenderTopAndBottom(false);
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
        public void render(GuiGraphics gfx, int mx, int my, float pt) {
            super.render(gfx, mx, my, pt);
            if (filteredEntries.isEmpty()) {
                int cx = OreConfigScreen.this.width / 2;
                gfx.drawCenteredString(font,
                        Component.translatable("gui.compactores.ui.empty"),
                        cx, this.y0 + 34, CompactUi.TEXT_SOFT);
                gfx.drawCenteredString(font,
                        Component.translatable("gui.compactores.ui.empty_hint"),
                        cx, this.y0 + 50, CompactUi.MUTED);
            }
        }

        @Override
        public int getRowWidth() { return Math.min(660, this.width - 24); }

        @Override
        protected int getScrollbarPosition() { return centerX + getRowWidth() / 2 + 6; }

        @OnlyIn(Dist.CLIENT)
        private class OreRow extends ObjectSelectionList.Entry<OreRow> {
            private final OreEntry entry;
            private final String modHeader;
            private final ItemStack icon;
            private final Component blockName;
            private float hoverAnimation;

            OreRow(OreEntry entry, String modHeader) {
                this.entry = entry;
                this.modHeader = modHeader;
                if (entry != null) {
                    Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(entry.blockId));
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
            public void render(GuiGraphics gfx, int idx, int top, int left,
                               int width, int height, int mx, int my, boolean hov, float pt) {

                if (entry == null && modHeader != null) {
                    CompactUi.roundedRect(gfx, left, top + 1, width, height - 2, CompactUi.CARD);
                    gfx.fill(left, top + 2, left + 3, top + height - 2, CompactUi.ACCENT);
                    int modTotal = 0, modEnabled = 0;
                    for (OreEntry e : oreEntries) {
                        if (e.modId.equals(modHeader)) { modTotal++; if (e.enabled) modEnabled++; }
                    }
                    boolean collapsed = collapsedMods.contains(modHeader);
                    String arrow = collapsed ? "\u25B6" : "\u25BC";
                    String label = arrow + "  " + modHeader;
                    gfx.drawString(font, Component.literal(label).withStyle(ChatFormatting.BOLD),
                            left + 10, top + (height - 8) / 2, CompactUi.TEXT, false);
                    String count = modEnabled + " / " + modTotal;
                    int countW = font.width(count) + 12;
                    CompactUi.chip(gfx, font, count, left + width - countW - 8,
                            top + (height - 14) / 2, CompactUi.ACCENT);
                    return;
                }

                if (entry == null) return;

                boolean warning = !entry.registered && entry.enabled;
                entry.toggleAnimation += ((entry.enabled ? 1f : 0f) - entry.toggleAnimation) * 0.24f;
                hoverAnimation += ((hov ? 1f : 0f) - hoverAnimation) * 0.24f;
                int rowBase = entry.enabled ? CompactUi.CARD : CompactUi.PANEL_SOFT;
                int rowBg = CompactUi.blend(rowBase, CompactUi.CARD_HOVER, hoverAnimation);
                CompactUi.roundedRect(gfx, left, top + 1, width, height - 2, rowBg);
                CompactUi.border(gfx, left, top + 1, width, height - 2, hov ? CompactUi.BORDER : CompactUi.BORDER_SOFT);

                int accent = entry.enabled ? CompactUi.ACCENT : CompactUi.BORDER;
                gfx.fill(left + 1, top + 4, left + 3, top + height - 4, accent);

                int iconX = left + 8;
                int iconY = top + Math.max(3, (height - 22) / 2);
                if (!icon.isEmpty()) {
                    gfx.pose().pushPose();
                    gfx.pose().translate(iconX, iconY, 0);
                    gfx.pose().scale(1.15f, 1.15f, 1f);
                    gfx.renderItem(icon, 0, 0);
                    gfx.pose().popPose();
                }

                int textX = iconX + 22;
                String modBadge = "[" + entry.modId + "]";
                int badgeW = font.width(modBadge);
                int badgeX = left + width - 36 - badgeW - 6;
                int maxNameW = Math.max(0, badgeX - textX - 8);
                Component nameComp = blockName.copy().withStyle(entry.enabled ? ChatFormatting.WHITE : ChatFormatting.GRAY);
                gfx.drawString(font, CompactUi.fitText(font, nameComp.getString(), maxNameW),
                        textX, top + 4, entry.enabled ? CompactUi.TEXT : CompactUi.TEXT_SOFT, false);

                CompactOre oreData = CompactOreRegistry.getOreByBaseBlock(entry.blockId);
                CompactUi.drawOreMetadata(gfx, font, entry.blockId, oreData,
                        textX, top + 16, badgeX - 8);

                gfx.drawString(font, modBadge, badgeX, top + 4, 0x997C9A8B, false);

                CompactUi.toggle(gfx, left + width - 30, top + 7, entry.toggleAnimation);

                if (warning) {
                    gfx.drawString(font, "!", left + width - 36, top + 4, CompactUi.WARNING, false);
                }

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
                    tooltipLines.add(Component.translatable(entry.enabled
                                    ? "gui.compactores.oreconfig.tooltip.row_enabled"
                                    : "gui.compactores.oreconfig.tooltip.row_disabled")
                            .withStyle(entry.enabled ? ChatFormatting.GREEN : ChatFormatting.RED));
                    if (warning) {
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

            private String trim(String text, int maxWidth) {
                if (font.width(text) <= maxWidth) return text;
                String result = text;
                while (result.length() > 2 && font.width(result + "...") > maxWidth) {
                    result = result.substring(0, result.length() - 1);
                }
                return result + "...";
            }
            @Override
            public boolean mouseClicked(double mx, double my, int btn) {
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
                    entry.touched = true;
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
