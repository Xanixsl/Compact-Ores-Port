package doublenegation.mods.compactores;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.*;

/**
 * Visual ore browser with modern UI: dropdown mod filter, gradient edges,
 * mod grouping headers, and tooltip rendering outside scissor.
 */
@Environment(EnvType.CLIENT)
public class OreBrowserScreen extends Screen {

    private static final int C_GOLD   = 0xFFFFAA00;
    private static final int C_GRAY   = 0xFFAAAAAA;
    private static final int C_WHITE  = 0xFFFFFFFF;
    private static final int C_GREEN  = 0xFF55FF55;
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
    private final List<String> dropdownItems = new ArrayList<>();
    private int dropdownScrollOffset = 0;

    // Collapsible mod headers
    private final Set<String> collapsedMods = new HashSet<>();

    // Pending tooltip from list entries
    private List<Component> pendingListTooltip;
    private int pendingTipX, pendingTipY;

    // Layout
    private int panelW, panelLeft;

    public OreBrowserScreen(OreConfigScreen parent) {
        super(Component.translatable("gui.compactores.browser.title"));
        this.parent = parent;
        buildBlockList();
    }

    // Prevent default background rendering (blur/darken) since we draw our own
    @Override
    public void renderBackground(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
    }

    /* ═══════════════════════════════════════════════════════════════════
     *  BUILD & FILTER
     * ═══════════════════════════════════════════════════════════════════ */

    private void buildBlockList() {
        allBlocks.clear();

        for (var entry : BuiltInRegistries.BLOCK.entrySet()) {
            ResourceLocation blockId = entry.getKey().location();
            Block block = entry.getValue();
            String fullId = blockId.toString();
            String modId = blockId.getNamespace();

            if (CompactOres.MOD_ID.equals(modId)) continue;
            if (block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) continue;

            boolean isOre = OreConfigScreen.isLikelyOre(block, blockId);
            boolean enabled = parent.isOreEnabled(fullId);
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
            dropdownScrollOffset = 0;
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
        panelW = Math.min(420, this.width - 16);
        panelLeft = cx - panelW / 2;
        int btnH = 20;

        // ── Row 1: Mod filter dropdown + Search ──
        int filterW = Math.min(160, panelW / 3);
        int searchW = panelW - filterW - 4;

        modFilterBtn = addRenderableWidget(Button.builder(getModFilterLabel(), b -> toggleDropdown())
                .bounds(panelLeft, 32, filterW, btnH).build());
        dropdownX = panelLeft;
        dropdownY = 32 + btnH;
        dropdownW = filterW;

        searchBox = new EditBox(this.font, panelLeft + filterW + 4, 32, searchW, btnH,
                Component.translatable("gui.compactores.browser.search"));
        searchBox.setSuggestion(Component.translatable("gui.compactores.browser.search_hint").getString());
        searchBox.setMaxLength(100);
        searchBox.setResponder(this::onSearchChanged);
        addRenderableWidget(searchBox);

        // ── Block list with gradient edges ──
        int listTop = 56;
        int listBot = this.height - 40;
        if (listBot > listTop + 24) {
            blockList = new BlockListWidget(this.minecraft, this.width, listTop, listBot, 22, cx);
            addRenderableWidget(blockList);
        }

        // ── Bottom: Done button ──
        int doneW = Math.min(140, panelW / 2);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> closeAndReturn())
                .bounds(cx - doneW / 2, this.height - 32, doneW, btnH).build());
    }

    private void onSearchChanged(String text) {
        // Clear/restore search hint
        if (searchBox != null) {
            searchBox.setSuggestion(text.isEmpty()
                    ? Component.translatable("gui.compactores.browser.search_hint").getString()
                    : "");
        }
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
    public void render(GuiGraphics guiGraphics, int mx, int my, float pt) {
        guiGraphics.fill(0, 0, this.width, this.height, 0xC0101010);
        int cx = this.width / 2;

        // ── Modern header ──
        guiGraphics.fill(0, 0, this.width, 28, 0xC0080808);
        guiGraphics.fill(0, 28, this.width, 29, 0x60FFAA00);
        guiGraphics.fill(0, 29, this.width, 30, 0x20FFAA00);

        guiGraphics.drawCenteredString(this.font,
                Component.translatable("gui.compactores.browser.title")
                        .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                cx, 4, C_GOLD);

        // Subtitle with counts
        int enabledCount = 0;
        for (BlockEntry be : filteredBlocks) if (be.enabled) enabledCount++;

        String stats = Component.translatable("gui.compactores.browser.result_count",
                filteredBlocks.size(), allBlocks.size()).getString();
        if (enabledCount > 0) {
            stats += "  |  \u2714 " + enabledCount;
        }
        guiGraphics.drawCenteredString(this.font, stats, cx, 16, C_GRAY);

        // ── Modern footer ──
        guiGraphics.fill(0, this.height - 40, this.width, this.height, 0xC0080808);
        guiGraphics.fill(0, this.height - 41, this.width, this.height - 40, 0x20FFAA00);
        guiGraphics.fill(0, this.height - 40, this.width, this.height - 39, 0x60FFAA00);

        // Added count badge
        if (addedCount > 0) {
            String badge = "+" + addedCount;
            guiGraphics.drawString(this.font,
                    Component.literal(badge).withStyle(ChatFormatting.GREEN),
                    panelLeft + panelW - font.width(badge) - 4, this.height - 32, C_GREEN);
        }

        pendingListTooltip = null;
        // When dropdown is open, pass fake mouse coords so underlying widgets don't highlight
        int renderMx = modDropdownOpen ? -1 : mx;
        int renderMy = modDropdownOpen ? -1 : my;
        super.render(guiGraphics, renderMx, renderMy, pt);

        // Gradient edges & accent borders for block list (render() is final on AbstractWidget)
        if (blockList != null) {
            int w = this.width;
            int ly0 = blockList.getY();
            int ly1 = blockList.getY() + blockList.getHeight();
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
            // Render list tooltip outside scissor
            if (pendingListTooltip != null) {
                guiGraphics.setComponentTooltipForNextFrame(this.font, pendingListTooltip, pendingTipX, pendingTipY);
            }
        }

        // Render dropdown over everything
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
        int maxVis = getDropdownMaxVisible();
        int ddH = maxVis * itemH + 4;

        // Clamp scroll offset
        int maxScroll = Math.max(0, dropdownItems.size() - maxVis);
        if (dropdownScrollOffset > maxScroll) dropdownScrollOffset = maxScroll;
        if (dropdownScrollOffset < 0) dropdownScrollOffset = 0;

        // Dropdown renders above all other widgets

        guiGraphics.fill(dropdownX - 1, dropdownY - 1, dropdownX + dropdownW + 1, dropdownY + ddH + 1, 0xFF333333);
        guiGraphics.fill(dropdownX, dropdownY, dropdownX + dropdownW, dropdownY + ddH, 0xF0222222);

        for (int i = 0; i < maxVis; i++) {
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
                int cnt = 0;
                for (BlockEntry be : allBlocks) if (be.modId.equals(mod)) cnt++;
                display = mod + " (" + cnt + ")";
            }

            int maxTxtW = dropdownW - 8;
            if (font.width(display) > maxTxtW) {
                while (display.length() > 3 && font.width(display + "...") > maxTxtW)
                    display = display.substring(0, display.length() - 1);
                display += "...";
            }

            int color = isSel ? 0xFFFFFF55 : (hov ? 0xFFFFFFFF : 0xFFBBBBBB);
            guiGraphics.drawString(this.font, (isSel ? "\u25B6 " : "  ") + display,
                    dropdownX + 4, iy + 2, color);
        }

        // Scroll indicators
        if (dropdownScrollOffset > 0) {
            guiGraphics.drawCenteredString(this.font, "\u25B2", dropdownX + dropdownW / 2, dropdownY - 1, 0x80FFFFFF);
        }
        if (dropdownScrollOffset < maxScroll) {
            guiGraphics.drawCenteredString(this.font, "\u25BC", dropdownX + dropdownW / 2, dropdownY + ddH - 2, 0x80FFFFFF);
        }


    }

    /* ═══════════════════════════════════════════════════════════════════
     *  MOUSE HANDLING (dropdown intercept)
     * ═══════════════════════════════════════════════════════════════════ */

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean recent) {
        double mx = event.x(), my = event.y();
        if (modDropdownOpen) {
            int itemH = 14;
            int maxVis = getDropdownMaxVisible();
            int ddH = maxVis * itemH + 4;

            if (mx >= dropdownX && mx < dropdownX + dropdownW
                    && my >= dropdownY && my < dropdownY + ddH) {
                int idx = (int) ((my - dropdownY - 2) / itemH) + dropdownScrollOffset;
                if (idx >= dropdownScrollOffset && idx < Math.min(dropdownItems.size(), dropdownScrollOffset + maxVis)) {
                    selectModFromDropdown(dropdownItems.get(idx));
                    return true;
                }
            }
            modDropdownOpen = false;
            return true;
        }
        return super.mouseClicked(event, recent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modDropdownOpen) {
            int itemH = 14;
            int maxVis = getDropdownMaxVisible();
            int ddH = maxVis * itemH + 4;
            if (mouseX >= dropdownX && mouseX < dropdownX + dropdownW
                    && mouseY >= dropdownY && mouseY < dropdownY + ddH) {
                dropdownScrollOffset -= (int) verticalAmount;
                int maxScroll = Math.max(0, dropdownItems.size() - maxVis);
                dropdownScrollOffset = Math.max(0, Math.min(dropdownScrollOffset, maxScroll));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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

    @Environment(EnvType.CLIENT)
    private class BlockListWidget extends ObjectSelectionList<BlockListWidget.BlockRow> {
        private final int centerX;

        public BlockListWidget(Minecraft mc, int w, int top, int bot, int itemH, int cx) {
            super(mc, w, bot - top, top, itemH);
            this.centerX = cx;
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
        public int getRowWidth() { return Math.min(390, this.width - 20); }

        @Environment(EnvType.CLIENT)
        private class BlockRow extends ObjectSelectionList.Entry<BlockRow> {
            private final BlockEntry entry;
            private final String modHeader;

            BlockRow(BlockEntry entry, String modHeader) {
                this.entry = entry;
                this.modHeader = modHeader;
            }

            @Override
            public void renderContent(GuiGraphics guiGraphics, int mx, int my, boolean hov, float pt) {
                int top = this.getContentY();
                int left = this.getContentX();
                int width = this.getContentWidth();
                int height = this.getContentHeight();
                int idx = BlockListWidget.this.children().indexOf(this);

                // ── Mod group header ──
                if (entry == null && modHeader != null) {
                    boolean collapsed = collapsedMods.contains(modHeader);
                    guiGraphics.fill(left, top, left + width, top + height, 0x30FFAA00);
                    guiGraphics.fill(left, top + height - 1, left + width, top + height, 0x40FFAA00);

                    int modCount = 0, modEnabled = 0;
                    for (BlockEntry be : filteredBlocks) {
                        if (be.modId.equals(modHeader)) { modCount++; if (be.enabled) modEnabled++; }
                    }
                    String arrow = collapsed ? "\u25B6" : "\u25BC";
                    String label = arrow + " " + modHeader + "  (" + modEnabled + "/" + modCount + ")";
                    guiGraphics.drawString(font,
                            Component.literal(label).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD),
                            left + 4, top + (height - 8) / 2, C_GOLD);
                    return;
                }

                if (entry == null) return;

                // ── Block entry row ──
                int bg;
                if (hov) {
                    bg = 0x40FFFFFF;
                } else if (entry.enabled) {
                    bg = 0x20005500;
                } else {
                    bg = idx % 2 == 0 ? 0x12FFFFFF : 0x08FFFFFF;
                }
                guiGraphics.fill(left, top, left + width, top + height, bg);

                // Left accent bar
                int accentColor = entry.enabled ? 0xC055FF55 : (entry.isOre ? 0xC0FFAA00 : 0x30FFFFFF);
                guiGraphics.fill(left, top, left + 2, top + height, accentColor);

                // Status icon
                if (entry.enabled) {
                    guiGraphics.drawString(font, "\u2714", left + 4, top + 6, 0xFF55FF55);
                } else if (entry.isOre) {
                    guiGraphics.drawString(font, "\u25C6", left + 4, top + 6, 0xFFFFAA00);
                }

                // Block icon
                int iconX = left + 14;
                int iconY = top + 3;
                if (!entry.icon.isEmpty()) {
                    guiGraphics.renderItem(entry.icon, iconX, iconY);
                }

                // Block name
                int textX = iconX + 20;
                ChatFormatting nameFmt = entry.enabled ? ChatFormatting.GREEN
                        : (entry.isOre ? ChatFormatting.WHITE : ChatFormatting.GRAY);
                guiGraphics.drawString(font, entry.name.copy().withStyle(nameFmt),
                        textX, top + 2, C_WHITE);

                // Block ID (second line)
                String shortId = entry.fullId;
                Component idComp = Component.literal(shortId).withStyle(ChatFormatting.DARK_GRAY);
                guiGraphics.drawString(font, idComp, textX, top + 12, 0xFF666666);

                // Mod badge (right side)
                String modBadge = "[" + entry.modId + "]";
                int modW = font.width(modBadge);
                guiGraphics.drawString(font, modBadge, left + width - modW - 2, top + 6, 0xFF555555);

                // ORE tag for unselected ore blocks
                if (entry.isOre && !entry.enabled) {
                    String oreTag = "ORE";
                    int tagW = font.width(oreTag);
                    int tagX = left + width - modW - tagW - 8;
                    guiGraphics.drawString(font,
                            Component.literal(oreTag).withStyle(ChatFormatting.GOLD),
                            tagX, top + 6, C_GOLD);
                }

                // ── Tooltip (set pending, rendered outside scissor) ──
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
            public boolean mouseClicked(MouseButtonEvent event, boolean recent) {
                int btn = event.button();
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
