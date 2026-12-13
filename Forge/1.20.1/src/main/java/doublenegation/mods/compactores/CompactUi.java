package doublenegation.mods.compactores;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** Small shared visual system for Compact Ores' in-game screens. */
@OnlyIn(Dist.CLIENT)
public final class CompactUi {

    public static final int BG_TOP       = 0xF20B0B0C;
    public static final int BG_BOTTOM    = 0xF0111113;
    public static final int PANEL        = 0xF20F0F11;
    public static final int PANEL_SOFT   = 0xF0161619;
    public static final int CARD         = 0xF01D1D20;
    public static final int CARD_HOVER   = 0xF028282C;
    public static final int BORDER       = 0x80606066;
    public static final int BORDER_SOFT  = 0x40404044;
    public static final int ACCENT       = 0xFFEDEDED;
    public static final int ACCENT_SOFT  = 0x28FFFFFF;
    public static final int TEAL         = 0xFFEDEDED;
    public static final int TEXT         = 0xFFF5F5F5;
    public static final int TEXT_SOFT    = 0xFFC8C8C8;
    public static final int MUTED        = 0xFF8A8A8A;
    public static final int SUCCESS      = 0xFFEDEDED;
    public static final int DANGER       = 0xFFFF7D7D;
    public static final int WARNING      = 0xFFFFD166;
    public static final int SHADOW       = 0x60000000;

    private static final float ITEM_ICON_SIZE = 16.0f;
    private static final float ORE_ICON_SCALE = 1.15f;
    private static final float ICON_SLOT_WIDTH = 20.0f;

    private CompactUi() {}

    /** 25% dim layer for screens that should expose the world behind them. */
    public static void backgroundSubtle(GuiGraphics gfx, int width, int height) {
        gfx.fill(0, 0, width, height, 0x40070A0F);
        gfx.fill(0, 0, width, 1, 0x20FFFFFF);
        gfx.fill(0, height - 1, width, height, 0x10FFFFFF);
    }

    public static void background(GuiGraphics gfx, int width, int height) {
        gfx.fill(0, 0, width, height, BG_TOP);
        int bands = 24;
        for (int i = 0; i < bands; i++) {
            int y0 = i * height / bands;
            int y1 = (i + 1) * height / bands;
            float t = (i + 1f) / bands;
            gfx.fill(0, y0, width, y1, blend(BG_TOP, BG_BOTTOM, t));
        }
        // Static top/bottom accents only; no moving strip.
        gfx.fill(0, 0, width, 2, 0x20FFFFFF);
        gfx.fill(0, height - 2, width, height, 0x10FFFFFF);
    }

    /** Main elevated surface: shadow, panel, border, accent hairline. */
    public static void panel(GuiGraphics gfx, int x, int y, int w, int h) {
        gfx.fill(x + 4, y + 4, x + w + 4, y + h + 4, SHADOW);
        roundedRect(gfx, x, y, w, h, PANEL);
        border(gfx, x, y, w, h, BORDER);
        gfx.fill(x + 1, y + 1, x + w - 1, y + 2, ACCENT_SOFT);
    }

    public static void card(GuiGraphics gfx, int x, int y, int w, int h) {
        roundedRect(gfx, x, y, w, h, CARD);
        border(gfx, x, y, w, h, BORDER_SOFT);
    }

    public static void field(GuiGraphics gfx, int x, int y, int w, int h, boolean focused) {
        roundedRect(gfx, x, y, w, h, focused ? CARD_HOVER : CARD);
        border(gfx, x, y, w, h, focused ? ACCENT : BORDER_SOFT);
    }

    public static void roundedRect(GuiGraphics gfx, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.min(3, Math.min(w / 2, h / 2));
        gfx.fill(x + r, y, x + w - r, y + h, color);
        gfx.fill(x, y + r, x + w, y + h - r, color);
        gfx.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
    }

    public static void border(GuiGraphics gfx, int x, int y, int w, int h, int color) {
        gfx.fill(x + 2, y, x + w - 2, y + 1, color);
        gfx.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
        gfx.fill(x, y + 2, x + 1, y + h - 2, color);
        gfx.fill(x + w - 1, y + 2, x + w, y + h - 2, color);
    }

    public static void divider(GuiGraphics gfx, int x, int y, int w, int color) {
        gfx.fill(x, y, x + w, y + 1, color);
    }

    public static int chip(GuiGraphics gfx, Font font, String text, int x, int y, int color) {
        int w = font.width(text) + 12;
        int h = 14;
        roundedRect(gfx, x, y, w, h, 0x24FFFFFF);
        border(gfx, x, y, w, h, 0x24FFFFFF);
        gfx.drawString(font, text, x + 6, y + 3, color, false);
        return w;
    }

    public static int chipTinted(GuiGraphics gfx, Font font, String text, int x, int y,
                                 int bg, int border, int textColor) {
        int w = font.width(text) + 12;
        int h = 14;
        roundedRect(gfx, x, y, w, h, bg);
        border(gfx, x, y, w, h, border);
        gfx.drawString(font, text, x + 6, y + 3, textColor, false);
        return w;
    }
    public static void toggle(GuiGraphics gfx, int x, int y, boolean on) {
        toggle(gfx, x, y, on ? 1f : 0f);
    }

    public static void toggle(GuiGraphics gfx, int x, int y, float progress) {
        progress = Math.max(0f, Math.min(1f, progress));
        int track = blend(0x60465B6C, 0x8057D6C3, progress);
        roundedRect(gfx, x, y, 24, 12, track);
        border(gfx, x, y, 24, 12, blend(BORDER, TEAL, progress));
        int knobX = x + 2 + Math.round(progress * 11f);
        gfx.fill(knobX, y + 2, knobX + 9, y + 10,
                blend(0xFFB8C9D6, 0xFFF2F7FB, progress));
    }
    public static int blend(int a, int b, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int aa = (a >>> 24) & 0xFF, ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF, br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int ra = Math.round(aa + (ba - aa) * t);
        int rr = Math.round(ar + (br - ar) * t);
        int rg = Math.round(ag + (bg - ag) * t);
        int rb = Math.round(ab + (bb - ab) * t);
        return (ra << 24) | (rr << 16) | (rg << 8) | rb;
    }

    public static int withAlpha(int color, int alpha) {
        return ((alpha & 0xFF) << 24) | (color & 0xFFFFFF);
    }

    /** Render a block/item icon centered in a fixed icon slot, not a guessed offset. */
    public static void renderCenteredItem(GuiGraphics gfx, ItemStack stack,
                                          int slotX, int rowTop, int rowHeight) {
        if (stack == null || stack.isEmpty()) return;

        float renderedSize = ITEM_ICON_SIZE * ORE_ICON_SCALE;
        float x = slotX + (ICON_SLOT_WIDTH - renderedSize) / 2.0f;
        float y = rowTop + (rowHeight - renderedSize) / 2.0f;

        gfx.pose().pushPose();
        try {
            gfx.pose().translate(x, y, 0);
            gfx.pose().scale(ORE_ICON_SCALE, ORE_ICON_SCALE, 1.0f);
            gfx.renderItem(stack, 0, 0);
        } finally {
            gfx.pose().popPose();
        }
    }
    public static String shortId(String blockId) {
        if (blockId == null) return "";
        return blockId.startsWith("minecraft:") ? blockId.substring(10) : blockId;
    }

    public static int centeredInFooter(int footerTop, int footerHeight, int elementHeight) {
        return footerTop + (footerHeight - elementHeight) / 2;
    }
    public static String fitText(Font font, String text, int maxWidth) {
        if (text == null || maxWidth <= 0) return "";
        if (font.width(text) <= maxWidth) return text;
        String suffix = "...";
        int available = maxWidth - font.width(suffix);
        if (available <= 0) return "";
        return font.plainSubstrByWidth(text, available) + suffix;
    }

    public static void drawOreMetadata(GuiGraphics gfx, Font font, String blockId,
                                       CompactOre ore, int x, int y, int right) {
        String id = shortId(blockId);
        if (ore == null) {
            gfx.drawString(font, fitText(font, id, Math.max(0, right - x)),
                    x, y, 0xAA6C7783, false);
            return;
        }

        String rolls = "\u00d7" + ore.getMinRolls() + "\u2013" + ore.getMaxRolls();
        String probability = Math.round(ore.getSpawnProbability() * 100) + "%";
        int rollsWidth = font.width(rolls);
        int probabilityWidth = font.width(probability);
        int gapBeforeRolls = 30;
        int gapBeforeProbability = 18;
        int available = right - x;
        if (available <= 0) return;
        int neededStats = gapBeforeRolls + rollsWidth + gapBeforeProbability + probabilityWidth;
        if (available < neededStats + 8) {
            gfx.drawString(font, fitText(font, id, available), x, y, 0xAA6C7783, false);
            return;
        }
        int availableIdWidth = available - neededStats;
        int idWidth = Math.max(0, Math.min(120, availableIdWidth));

        gfx.drawString(font, fitText(font, id, idWidth), x, y, 0xAA6C7783, false);
        int rollsX = x + idWidth + gapBeforeRolls;
        gfx.drawString(font, rolls, rollsX, y, 0xFFFFA64D, false);
        int probabilityX = rollsX + rollsWidth + gapBeforeProbability;
        gfx.drawString(font, probability, probabilityX, y, 0xFF6EE7A1, false);
    }
    public static String countLabel(int value, int total) {
        return value + " / " + total;
    }
}
