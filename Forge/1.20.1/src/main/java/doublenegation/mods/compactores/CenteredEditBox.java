package doublenegation.mods.compactores;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

/** EditBox that keeps its placeholder and value visually centered. */
@OnlyIn(Dist.CLIENT)
public class CenteredEditBox extends EditBox {

    private final Font centeredFont;
    private Component centeredHint;

    public CenteredEditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
        this.centeredFont = font;
    }

    @Override
    public void setHint(Component hint) {
        super.setHint(hint);
        this.centeredHint = hint;
    }

    @Override
    public void renderWidget(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        if (!visible) return;
        boolean empty = getValue().isEmpty();
        Component shown = empty ? centeredHint : Component.literal(getValue());
        if (shown == null) shown = Component.empty();
        int color = empty ? 0xFF6F6A60 : (isFocused() ? 0xFFF2F7FB : 0xFFB8C9D6);
        int tx = getX() + (getWidth() - centeredFont.width(shown)) / 2;
        int ty = getY() + (getHeight() - 8) / 2 + 1;
        gfx.drawString(centeredFont, shown, tx, ty, color, false);
        if (isFocused() && !empty) {
            int cursorX = tx + centeredFont.width(shown) + 1;
            gfx.fill(cursorX, getY() + 4, cursorX + 1, getY() + getHeight() - 4, 0xFFF2F7FB);
        }
    }
}
