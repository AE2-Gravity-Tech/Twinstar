package com.lumina.twinstar.client;

import com.lumina.twinstar.client.ui.PixelIcon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * A 16x16 button for other screens' toolbars. A named class with its own constructor, not an anonymous subclass of
 * {@link Button}: CI's compiler names two parameters of the anonymous constructor alike and refuses it.
 */
final class ToolbarButton extends Button {
    private final String[] icon;

    private ToolbarButton(int x, int y, Component message, OnPress onPress, String[] icon) {
        super(x, y, 16, 16, message, onPress, java.util.function.Supplier::get);
        this.icon = icon;
    }

    static Button create(int x, int y, String name, Runnable onPress, String[] icon, String tooltipKey) {
        Button b = new ToolbarButton(x, y, Component.translatable(name), btn -> onPress.run(), icon);
        b.setTooltip(Tooltip.create(Component.translatable(tooltipKey)));
        return b;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        // AE2's toolbar background lies at z 1: above it, like AE2's own icons
        g.pose().pushPose();
        g.pose().translate(0, 0, 10);
        g.fill(getX(), getY(), getX() + width, getY() + height, isHoveredOrFocused() ? 0xFFA082F0 : 0xFF4E4474);
        g.fill(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1, isHoveredOrFocused() ? 0xFF2C2642 : 0xFF1E1C2C);
        PixelIcon.draw(g, icon, getX() + 4, getY() + 4, 0xFFDEDEEA);
        g.pose().popPose();
    }
}
