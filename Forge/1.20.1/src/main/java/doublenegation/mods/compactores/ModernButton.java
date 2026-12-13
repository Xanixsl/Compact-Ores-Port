package doublenegation.mods.compactores;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** A compact, theme-aware button used across the Compact Ores screens. */
@OnlyIn(Dist.CLIENT)
public class ModernButton extends Button {

    public enum Style { PRIMARY, SECONDARY, GHOST, DANGER }

    private final Style style;
    private boolean selected;
    private float hoverAnimation;

    public ModernButton(int x, int y, int width, int height, Component message,
                        OnPress onPress, Style style) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.style = style;
    }

    public ModernButton selected(boolean selected) {
        this.selected = selected;
        return this;
    }

    public boolean isSelected() {
        return selected;
    }

    @Override
    protected void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        if (!visible) return;
        Minecraft mc = Minecraft.getInstance();
        float target = active && isHoveredOrFocused() ? 1f : 0f;
        hoverAnimation += (target - hoverAnimation) * 0.28f;
        boolean hover = hoverAnimation > 0.5f;
        int bg;
        int border;
        int text;

        if (!active) {
            bg = 0x30101012;
            border = 0x30404044;
            text = CompactUi.MUTED;
        } else if (style == Style.PRIMARY) {
            bg = CompactUi.blend(CompactUi.ACCENT, 0xFFFFFFFF, 0.14f * hoverAnimation);
            border = CompactUi.blend(0xFF8A8A8A, 0xFFFFFFFF, hoverAnimation);
            text = 0xFF101010;
        } else if (style == Style.DANGER) {
            bg = CompactUi.blend(0x24FF7D7D, 0x45FF7D7D, hoverAnimation);
            border = CompactUi.DANGER;
            text = CompactUi.blend(CompactUi.DANGER, 0xFFFFB0B0, hoverAnimation);
        } else if (style == Style.GHOST) {
            bg = selected ? 0x1AFFFFFF : CompactUi.blend(CompactUi.PANEL, 0x30FFFFFF, hoverAnimation);
            border = selected ? 0xE6FFFFFF : CompactUi.blend(CompactUi.BORDER_SOFT, CompactUi.BORDER, hoverAnimation);
            text = selected ? 0xFFFFFFFF : CompactUi.blend(CompactUi.TEXT_SOFT, CompactUi.TEXT, hoverAnimation);
        } else {
            bg = selected ? CompactUi.ACCENT_SOFT : CompactUi.blend(CompactUi.CARD, CompactUi.CARD_HOVER, hoverAnimation);
            border = selected ? CompactUi.ACCENT : CompactUi.blend(CompactUi.BORDER_SOFT, 0x90606066, hoverAnimation);
            text = selected ? CompactUi.ACCENT : CompactUi.blend(CompactUi.TEXT_SOFT, CompactUi.TEXT, hoverAnimation);
        }

        if (selected && active) {
            gfx.fill(getX() - 2, getY() - 2, getX() + getWidth() + 2, getY() + getHeight() + 2, 0x08FFFFFF);
            gfx.fill(getX() - 1, getY() - 1, getX() + getWidth() + 1, getY() + getHeight() + 1, 0x10FFFFFF);
        }
        CompactUi.roundedRect(gfx, getX(), getY(), getWidth(), getHeight(), bg);
        CompactUi.border(gfx, getX(), getY(), getWidth(), getHeight(), border);
        if (style == Style.PRIMARY && active) {
            gfx.fill(getX() + 3, getY() + getHeight() - 2,
                    getX() + getWidth() - 3, getY() + getHeight() - 1, 0x80FFFFFF);
        }
        if (isFocused() && active) {
            gfx.fill(getX() + 3, getY() + getHeight() - 3,
                    getX() + getWidth() - 3, getY() + getHeight() - 1, CompactUi.TEAL);
        }

        Component message = getMessage();
        int textWidth = mc.font.width(message);
        int maxWidth = getWidth() - 8;
        if (textWidth > maxWidth) {
            String raw = message.getString();
            while (raw.length() > 2 && mc.font.width(raw + "...") > maxWidth) {
                raw = raw.substring(0, raw.length() - 1);
            }
            message = Component.literal(raw + "...");
        }
        int textX = getX() + (getWidth() - mc.font.width(message)) / 2;
        gfx.drawString(mc.font, message, textX,
                getY() + (getHeight() - 8) / 2 + 1, text, false);
    }
}
