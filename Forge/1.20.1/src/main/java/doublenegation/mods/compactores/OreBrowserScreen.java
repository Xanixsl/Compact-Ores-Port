package doublenegation.mods.compactores;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * Visual ore browser with modern UI: dropdown mod filter, gradient edges,
 * mod grouping headers, and tooltip rendering outside scissor.
 */
@OnlyIn(Dist.CLIENT)
public class OreBrowserScreen extends Screen {

    private static final int C_GOLD   = 0xFFAA00;
    private static final int C_GRAY   = 0xAAAAAA;
    private static final int C_WHITE  = 0xFFFFFF;
    private static final int C_GREEN  = 0x55FF55;
    private static final String ALL_MODS = "__all__";

    private final OreConfigScreen parent;

    private final List<BlockEntry> allBlocks = new ArrayList<>();
    private final List<BlockEntry> filteredBlocks = new ArrayList<>();
    private final List<String> modList = new ArrayList<>();

    private EditBox searchBox;
    private BlockListWidget blockList;
    private Button modFilterBtn;
    private String lastSearch = "";
    private int addedCount = 0;

    // Mod dropdown
    private String selectedMod = ALL_MODS;
    private boolean modDropdownOpen = false;
    private int dropdownX, dropdownY, dropdownW;
    private int dropdownScroll;
    private final List<String> dropdownItems = new ArrayList<>();

    // Collapsible mod headers
    private final Set<String> collapsedMods = new HashSet<>();

    // Pending tooltip from list entries
    private List<Component> pendingListTooltip;
    private int pendingTipX, pendingTipY;
    private int plusX, plusY, plusW, plusH;
    private int footerTop, footerHeight, footerButtonY, footerCenterY;

    // Layout
    private int panelW, panelLeft, panelTop, toolbarY, listTop, listBottom;

    public OreBrowserScreen(OreConfigScreen parent) {
        super(Component.translatable("gui.compactores.browser.title"));
        this.parent = parent;
        buildBlockList();
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  BUILD & FILTER
     * ═══════════════════════════════════════════════════════════════════ */

    private void buildBlockList() {
        allBlocks.clear();
        java.util.Set<String> enabledIds = parent.getEnabledOreIds();

        for (var entry : ForgeRegistries.BLOCKS.getEntries()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            String fullId = blockId.toString();
            String modId = blockId.getNamespace();

            if (CompactOres.MOD_ID.equals(modId)) continue;
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) continue;

            boolean isOre = OreConfigScreen.isLikelyOre(block, blockId);
            boolean enabled = enabledIds.contains(fullId);
            if (!isOre && !enabled) continue;

            ItemStack stack = new ItemStack(block);
            Component name;
            try {
                name = stack.isEmpty() ? Component.literal(blockId.getPath()) : stack.getHoverName();
            } catch (Exception e) {
                name = Component.literal(blockId.getPath());
            }

            allBlocks.add(new BlockEntry(fullId, modId, block, stack, name, isOre, enabled));
        }

        // Build mod list
        Set<String> modIds = new TreeSet<>();
        for (BlockEntry be : allBlocks) modIds.add(be.modId);
        modList.clear();
        modList.addAll(modIds);

        allBlocks.sort((a, b) -> {
            if (a.enabled != b.enabled) return a.enabled ? -1 : 1;
            int mc = a.modId.compareTo(b.modId);
            if (mc != 0) return mc;
            if (a.isOre != b.isOre) return a.isOre ? -1 : 1;
            return a.fullId.compareTo(b.fullId);
        });

        applyFilter("");
    }

    private void applyFilter(String query) {
        filteredBlocks.clear();
        String lower = query.toLowerCase(Locale.ROOT).trim();

        for (BlockEntry be : allBlocks) {
            if (!ALL_MODS.equals(selectedMod) && !be.modId.equals(selectedMod)) continue;
            if (!lower.isEmpty()) {
                if (!be.fullId.toLowerCase(Locale.ROOT).contains(lower)
                        && !be.name.getString().toLowerCase(Locale.ROOT).contains(lower)) {
                    continue;
                }
            }
            filteredBlocks.add(be);
        }
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  MOD DROPDOWN
     * ═══════════════════════════════════════════════════════════════════ */

    private Component getModFilterLabel() {
        if (ALL_MODS.equals(selectedMod)) {
            return Component.translatable("gui.compactores.oreconfig.all_mods");
        }
        String label = selectedMod;
        int maxW = dropdownW - 14;
        if (font != null && font.width(label) > maxW) {
            while (label.length() > 3 && font.width(label + "...") > maxW)
                label = label.substring(0, label.length() - 1);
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
        applyFilter(searchBox != null ? searchBox.getValue() : "");
        if (blockList != null) blockList.refreshEntries();
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  INIT
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    protected void init() {
        int cx = this.width / 2;
        panelW = Math.min(700, this.width - 24);
        panelLeft = cx - panelW / 2;
        panelTop = 10;
        calculateFooter(panelTop, this.height - 20);
        int contentLeft = panelLeft + 14;
        int contentW = panelW - 28;
        int btnH = 20;

        toolbarY = panelTop + 48;
        int filterW = Math.min(160, contentW / 3);
        int searchW = contentW - filterW - 8;

        modFilterBtn = addRenderableWidget(new ModernButton(contentLeft, toolbarY, filterW, btnH,
                getModFilterLabel(), b -> toggleDropdown(), ModernButton.Style.SECONDARY));
        dropdownX = contentLeft;
        dropdownY = toolbarY + btnH;
        dropdownW = filterW;

        searchBox = new CenteredEditBox(this.font, contentLeft + filterW + 8, toolbarY, searchW, btnH,
                Component.translatable("gui.compactores.browser.search"));
        searchBox.setHint(Component.translatable("gui.compactores.browser.search_hint")
                .withStyle(ChatFormatting.DARK_GRAY));
        searchBox.setBordered(false);
        searchBox.setTextColor(CompactUi.TEXT);
        searchBox.setMaxLength(100);
        searchBox.setResponder(this::onSearchChanged);
        addRenderableWidget(searchBox);

        listTop = toolbarY + 28;
        listBottom = footerTop - 4;
        if (listBottom > listTop + 24) {
            blockList = new BlockListWidget(this.minecraft, this.width, listTop, listBottom, 30, cx);
            addRenderableWidget(blockList);
        }

        int doneW = 140;
        addRenderableWidget(new ModernButton(contentLeft + contentW - doneW, footerButtonY, doneW, btnH,
                CommonComponents.GUI_DONE, b -> closeAndReturn(), ModernButton.Style.PRIMARY));
    }
    private void calculateFooter(int top, int height) {
        footerHeight = 46;
        int panelBottom = top + height;
        footerTop = panelBottom - footerHeight;
        footerCenterY = footerTop + footerHeight / 2;
        footerButtonY = CompactUi.centeredInFooter(footerTop, footerHeight, 20);
    }
    private void onSearchChanged(String text) {
        if (!text.equals(lastSearch)) {
            lastSearch = text;
            applyFilter(text);
            if (blockList != null) blockList.refreshEntries();
        }
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  RENDER
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    public void render(GuiGraphics gfx, int mx, int my, float pt) {
        int contentLeft = panelLeft + 14;
        int contentW = panelW - 28;

        // Menu: vanilla dirt texture. In-world: keep the world visible with
        // a subtle dark tint. 1.20.1 has no native background-blur API.
        if (this.minecraft != null && this.minecraft.level == null) this.renderDirtBackground(gfx);
        CompactUi.backgroundSubtle(gfx, this.width, this.height);
        CompactUi.panel(gfx, panelLeft, panelTop, panelW, this.height - 20);

        gfx.drawString(this.font, Component.literal("COMPACT ORES").withStyle(ChatFormatting.BOLD),
                contentLeft, panelTop + 12, CompactUi.ACCENT, false);
        gfx.drawString(this.font, Component.translatable("gui.compactores.browser.title"),
                contentLeft, panelTop + 25, CompactUi.TEXT, false);
        int enabledCount = 0;
        for (BlockEntry be : filteredBlocks) if (be.enabled) enabledCount++;
        String stats = Component.translatable("gui.compactores.browser.result_count",
                filteredBlocks.size(), allBlocks.size()).getString();
        gfx.drawString(this.font, stats, contentLeft, panelTop + 38, CompactUi.MUTED, false);
        if (enabledCount > 0) {
            String on = Component.translatable("gui.compactores.config.on").getString() + ": " + enabledCount;
            int chipW = font.width(on) + 16;
            int chipX = panelLeft + panelW - 14 - chipW;
            int chipY = panelTop + 10;
            // Faint green-white attention glow behind the counter.
            CompactUi.roundedRect(gfx, chipX - 4, chipY - 4, chipW + 8, 22, 0x126EE7A1);
            CompactUi.roundedRect(gfx, chipX - 2, chipY - 2, chipW + 4, 18, 0x1E6EE7A1);
            CompactUi.chipTinted(gfx, font, on, chipX, chipY, 0x246EE7A1, 0x706EE7A1, 0xFFD9FFE9);
        }

        if (searchBox != null) {
            CompactUi.field(gfx, searchBox.getX() - 2, searchBox.getY() - 2,
                    searchBox.getWidth() + 4, searchBox.getHeight() + 4, searchBox.isFocused());
        }
        if (blockList != null) {
            CompactUi.card(gfx, panelLeft + 8, listTop - 4, panelW - 16,
                    Math.max(24, listBottom - listTop + 8));
        }

        CompactUi.divider(gfx, contentLeft, footerTop, contentW, CompactUi.BORDER_SOFT);
        int activeNow = 0;
        for (BlockEntry be : filteredBlocks) if (be.enabled) activeNow++;
        String footer = Component.translatable("gui.compactores.config.enabled_count",
                activeNow, filteredBlocks.size()).getString();
        gfx.drawString(this.font, footer, contentLeft, footerCenterY - this.font.lineHeight / 2, CompactUi.MUTED, false);
        plusX = plusY = plusW = plusH = 0;
        if (addedCount > 0) {
            plusX = contentLeft + font.width(footer) + 10;
            plusY = footerCenterY - this.font.lineHeight / 2;
            plusW = font.width("+" + addedCount) + 6;
            plusH = 12;
            gfx.drawString(this.font, Component.literal("+" + addedCount), plusX, plusY,
                    CompactUi.SUCCESS, false);
        }

        pendingListTooltip = null;
        super.render(gfx, mx, my, pt);

        if (pendingListTooltip != null && !modDropdownOpen) {
            gfx.renderTooltip(font, pendingListTooltip, Optional.empty(), pendingTipX, pendingTipY);
        }
        if (plusW > 0 && mx >= plusX && mx < plusX + plusW && my >= plusY && my < plusY + plusH) {
            gfx.renderTooltip(font, java.util.List.of(
                    Component.translatable("gui.compactores.browser.added_tooltip", addedCount)),
                    Optional.empty(), mx, my);
        }
        renderButtonTooltip(gfx, modFilterBtn, "gui.compactores.oreconfig.tooltip.mod_filter", mx, my);

        if (modDropdownOpen) {
            gfx.pose().pushPose();
            gfx.pose().translate(0, 0, 400);
            renderModDropdown(gfx, mx, my);
            gfx.pose().popPose();
        }
    }

    private void renderButtonTooltip(GuiGraphics gfx, Button btn, String langKey, int mx, int my) {
        if (btn != null && btn.isMouseOver(mx, my)) {
            String raw = Component.translatable(langKey).getString();
            java.util.List<Component> lines = new java.util.ArrayList<>();
            for (String line : raw.split("\n")) lines.add(Component.literal(line));
            gfx.renderTooltip(font, lines, Optional.empty(), mx, my);
        }
    }
    private void renderModDropdown(GuiGraphics gfx, int mx, int my) {
        int itemH = 16;
        int maxVis = Math.max(1, Math.min(dropdownItems.size(), (this.height - dropdownY - 20) / itemH));
        int maxScroll = Math.max(0, dropdownItems.size() - maxVis);
        dropdownScroll = Math.max(0, Math.min(dropdownScroll, maxScroll));
        int ddH = maxVis * itemH + 8;

        gfx.fill(dropdownX + 3, dropdownY + 3, dropdownX + dropdownW + 3, dropdownY + ddH + 3, 0x60000000);
        CompactUi.roundedRect(gfx, dropdownX, dropdownY, dropdownW, ddH, CompactUi.PANEL_SOFT);
        CompactUi.border(gfx, dropdownX, dropdownY, dropdownW, ddH, CompactUi.BORDER);
        for (int i = 0; i < maxVis; i++) {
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
                for (BlockEntry be : allBlocks) if (be.modId.equals(mod)) cnt++;
                display = mod + "  (" + cnt + ")";
            }
            int maxTxtW = dropdownW - 18;
            if (font.width(display) > maxTxtW) {
                while (display.length() > 3 && font.width(display + "...") > maxTxtW)
                    display = display.substring(0, display.length() - 1);
                display += "...";
            }
            int color = isSel ? CompactUi.ACCENT : (hov ? CompactUi.TEXT : CompactUi.TEXT_SOFT);
            gfx.drawString(font, (isSel ? "\u25B6 " : "   ") + display,
                    dropdownX + 7, iy + 4, color, false);
        }
        if (maxScroll > 0) {
            int trackTop = dropdownY + 6;
            int trackH = ddH - 12;
            int barH = Math.max(10, trackH * maxVis / dropdownItems.size());
            int barY = trackTop + (trackH - barH) * dropdownScroll / maxScroll;
            gfx.fill(dropdownX + dropdownW - 4, trackTop, dropdownX + dropdownW - 2, trackTop + trackH, 0x40151A26);
            gfx.fill(dropdownX + dropdownW - 4, barY, dropdownX + dropdownW - 2, barY + barH, CompactUi.ACCENT);
        }
    }
    /* ═══════════════════════════════════════════════════════════════════
     *  MOUSE HANDLING (dropdown intercept)
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (modDropdownOpen) {
            int itemH = 16;
            int maxVis = Math.min(dropdownItems.size(), (this.height - dropdownY - 20) / itemH);
            int ddH = maxVis * itemH + 4;

            if (mx >= dropdownX && mx < dropdownX + dropdownW
                    && my >= dropdownY && my < dropdownY + ddH) {
                int idx = (int) ((my - dropdownY - 2) / itemH);
                if (idx >= 0 && idx < maxVis) {
                    selectModFromDropdown(dropdownItems.get(idx));
                    return true;
                }
            }
            modDropdownOpen = false;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  CLOSE
     * ═══════════════════════════════════════════════════════════════════ */

    private void closeAndReturn() {
        parent.refreshList();
        if (this.minecraft != null) this.minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        closeAndReturn();
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  DATA CLASS
     * ═══════════════════════════════════════════════════════════════════ */

    private static class BlockEntry {
        final String fullId;
        final String modId;
        final Block block;
        final ItemStack icon;
        final Component name;
        final boolean isOre;
        boolean enabled;

        BlockEntry(String fullId, String modId, Block block, ItemStack icon,
                   Component name, boolean isOre, boolean enabled) {
            this.fullId = fullId;
            this.modId = modId;
            this.block = block;
            this.icon = icon;
            this.name = name;
            this.isOre = isOre;
            this.enabled = enabled;
        }
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  BLOCK LIST WIDGET with gradient edges + mod headers
     * ═══════════════════════════════════════════════════════════════════ */

    @OnlyIn(Dist.CLIENT)
    private class BlockListWidget extends ObjectSelectionList<BlockListWidget.BlockRow> {
        private final int centerX;

        public BlockListWidget(Minecraft mc, int w, int top, int bot, int itemH, int cx) {
            super(mc, w, bot, top, bot, itemH);
            this.centerX = cx;
            this.setRenderBackground(false);
            this.setRenderTopAndBottom(false);
            refreshEntries();
        }

        void refreshEntries() {
            this.clearEntries();
            String lastMod = null;
            for (BlockEntry entry : filteredBlocks) {
                // Insert mod group header
                if (!entry.modId.equals(lastMod)) {
                    this.addEntry(new BlockRow(null, entry.modId));
                    lastMod = entry.modId;
                }
                // Skip entries for collapsed mods
                if (!collapsedMods.contains(entry.modId)) {
                    this.addEntry(new BlockRow(entry, null));
                }
            }
        }

        @Override
        public void render(GuiGraphics gfx, int mx, int my, float pt) {
            super.render(gfx, mx, my, pt);
            if (filteredBlocks.isEmpty()) {
                int cx = OreBrowserScreen.this.width / 2;
                gfx.drawCenteredString(font, Component.translatable("gui.compactores.ui.empty"),
                        cx, this.y0 + 34, CompactUi.TEXT_SOFT);
                gfx.drawCenteredString(font, Component.translatable("gui.compactores.ui.empty_hint"),
                        cx, this.y0 + 50, CompactUi.MUTED);
            }
        }

        @Override
        public int getRowWidth() { return Math.min(660, this.width - 24); }

        @Override
        protected int getScrollbarPosition() { return centerX + getRowWidth() / 2 + 6; }
        @OnlyIn(Dist.CLIENT)
        private class BlockRow extends ObjectSelectionList.Entry<BlockRow> {
            private final BlockEntry entry;
            private final String modHeader;

            BlockRow(BlockEntry entry, String modHeader) {
                this.entry = entry;
                this.modHeader = modHeader;
            }

            @Override
            public void render(GuiGraphics gfx, int idx, int top, int left,
                               int width, int height, int mx, int my, boolean hov, float pt) {

                if (entry == null && modHeader != null) {
                    CompactUi.roundedRect(gfx, left, top + 1, width, height - 2, CompactUi.CARD);
                    gfx.fill(left, top + 2, left + 3, top + height - 2, CompactUi.ACCENT);
                    int modCount = 0, modEnabled = 0;
                    for (BlockEntry be : filteredBlocks) {
                        if (be.modId.equals(modHeader)) { modCount++; if (be.enabled) modEnabled++; }
                    }
                    boolean collapsed = collapsedMods.contains(modHeader);
                    String arrow = collapsed ? "\u25B6" : "\u25BC";
                    gfx.drawString(font, Component.literal(arrow + "  " + modHeader)
                            .withStyle(ChatFormatting.BOLD), left + 10, top + (height - 8) / 2,
                            CompactUi.TEXT, false);
                    CompactUi.chip(gfx, font, modEnabled + " / " + modCount,
                            left + width - font.width(modEnabled + " / " + modCount) - 20,
                            top + (height - 14) / 2, CompactUi.ACCENT);
                    return;
                }

                if (entry == null) return;

                int rowBase = entry.enabled ? CompactUi.CARD : CompactUi.PANEL_SOFT;
                CompactUi.roundedRect(gfx, left, top + 1, width, height - 2,
                        CompactUi.blend(rowBase, CompactUi.CARD_HOVER, hov ? 0.9f : 0f));
                CompactUi.border(gfx, left, top + 1, width, height - 2,
                        hov ? CompactUi.BORDER : CompactUi.BORDER_SOFT);
                int accentColor = entry.enabled ? CompactUi.ACCENT : CompactUi.BORDER;
                gfx.fill(left + 1, top + 4, left + 3, top + height - 4, accentColor);

                int iconX = left + 8;
                CompactUi.renderCenteredItem(gfx, entry.icon, iconX, top, height);
                int textX = iconX + 22;
                String state = entry.enabled
                        ? Component.translatable("gui.compactores.common.enabled").getString()
                        : Component.translatable("gui.compactores.common.disabled").getString();
                int statusW = font.width(state) + 12;
                int statusX = left + width - statusW - 24;
                int maxNameW = Math.max(0, statusX - textX - 8);

                gfx.drawString(font, CompactUi.fitText(font, entry.name.getString(), maxNameW),
                        textX, top + 4, entry.enabled ? CompactUi.TEXT : CompactUi.TEXT_SOFT, false);

                CompactOre browserOre = CompactOreRegistry.getOreByBaseBlock(entry.fullId);
                CompactUi.drawOreMetadata(gfx, font, entry.fullId, browserOre,
                        textX, top + 16, statusX - 8);

                if (!state.isEmpty()) {
                    CompactUi.chipTinted(gfx, font, state, statusX,
                            top + 4, entry.enabled ? 0x286EE7A1 : 0x28FF6E6E,
                            entry.enabled ? 0x806EE7A1 : 0x80FF6E6E,
                            entry.enabled ? 0xFF9CF0BE : 0xFFFF9292);
                }
                if (hov && mx >= left && mx <= left + width && my >= top && my <= top + height) {
                    List<Component> tips = new ArrayList<>();
                    tips.add(entry.name.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
                    tips.add(Component.literal(entry.fullId).withStyle(ChatFormatting.GRAY));
                    tips.add(Component.empty());

                    if (entry.isOre) {
                        tips.add(Component.translatable("gui.compactores.browser.tooltip.detected_ore")
                                .withStyle(ChatFormatting.GOLD));
                    }

                    CompactOre oreData = CompactOreRegistry.getOreByBaseBlock(entry.fullId);
                    if (oreData != null) {
                        tips.add(Component.translatable("item.compactores.tooltip.drops",
                                oreData.getMinRolls(), oreData.getMaxRolls()).withStyle(ChatFormatting.GOLD));
                        int pctChance = Math.round(oreData.getSpawnProbability() * 100);
                        tips.add(Component.translatable("item.compactores.tooltip.spawn_chance",
                                pctChance + "%").withStyle(ChatFormatting.GREEN));
                    }

                    if (entry.enabled) {
                        tips.add(Component.translatable("gui.compactores.browser.tooltip.enabled")
                                .withStyle(ChatFormatting.GREEN));
                    } else {
                        tips.add(Component.translatable("gui.compactores.browser.tooltip.disabled")
                                .withStyle(ChatFormatting.DARK_GRAY));
                    }
                    tips.add(Component.translatable("gui.compactores.oreconfig.tooltip.row_click")
                            .withStyle(ChatFormatting.DARK_GRAY));

                    OreBrowserScreen.this.pendingListTooltip = tips;
                    OreBrowserScreen.this.pendingTipX = mx;
                    OreBrowserScreen.this.pendingTipY = my;
                }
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
                    if (blockList != null) blockList.refreshEntries();
                    return true;
                }
                if (btn == 0 && entry != null) {
                    entry.enabled = !entry.enabled;
                    if (entry.enabled) {
                        parent.addOrEnable(entry.fullId);
                        addedCount++;
                    } else {
                        parent.disableOre(entry.fullId);
                    }
                    return true;
                }
                return false;
            }

            @Override
            public Component getNarration() {
                return entry != null ? entry.name : Component.literal(modHeader != null ? modHeader : "");
            }
        }
    }
}
