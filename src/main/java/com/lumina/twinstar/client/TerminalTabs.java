package com.lumina.twinstar.client;

import appeng.api.stacks.AEKey;
import com.lumina.twinstar.client.ui.PixelIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.function.Supplier;

/**
 * The pages behind the terminal's one button, and the tab strip each of them draws to get to the others. Carries what a page needs
 * from the terminal: the way back to it and what it listed.
 */
public record TerminalTabs(Supplier<Screen> back, Map<AEKey, Long> stored) {
    static final int HEIGHT = 18;
    private static final String[] ICON = {
            "........", ".##..##.", ".##..##.", "........", "........", ".##..##.", ".##..##.", "........"};

    enum Tab {
        THEORY("theory"), USAGE("usage"), REQUESTS("requests"), FINDER("finder");

        private final Component label;

        Tab(String key) {
            this.label = Component.translatable("gui.twinstar." + key + ".title");
        }
    }

    // the page left last is the one the button opens next
    private static Tab last = Tab.THEORY;

    void open(Tab tab) {
        last = tab;
        Minecraft.getInstance().setScreen(switch (tab) {
            case THEORY -> new TheoryScreen(null, back, this);
            case USAGE -> new UsageScreen(back, this);
            case REQUESTS -> new RequesterScreen(back, stored);
            case FINDER -> new FinderScreen(back, stored);
        });
    }

    void openLast() {
        open(last);
    }

    /** The tabs from the top left corner, squeezed into {@code maxWidth}. */
    static void draw(GuiGraphics g, Font font, int mx, int my, Tab current, int maxWidth) {
        int x = 0;
        for (Tab tab : Tab.values()) {
            int w = width(font, tab, maxWidth);
            boolean open = tab == current;
            boolean hot = !open && mx >= x && mx < x + w && my >= 0 && my < HEIGHT - 1;
            g.fill(x, 0, x + w, open ? HEIGHT : HEIGHT - 1, open ? NetworkPanelScreen.WINDOW
                    : hot ? NetworkPanelScreen.ROW_HOT : NetworkPanelScreen.PANEL);
            if (open)
                g.fill(x, 0, x + w, 2, NetworkPanelScreen.ACCENT);
            g.fill(x + w - 1, 0, x + w, HEIGHT - 1, NetworkPanelScreen.LINE);
            String text = tab.label.getString();
            if (font.width(text) > w - 6)
                text = font.plainSubstrByWidth(text, Math.max(0, w - 6 - font.width("…"))) + "…";
            g.drawString(font, text, x + (w - font.width(text)) / 2, 6,
                    open || hot ? NetworkPanelScreen.TEXT : NetworkPanelScreen.DIM, false);
            x += w;
        }
    }

    static @Nullable Tab at(Font font, double mx, double my, int maxWidth) {
        if (my < 0 || my >= HEIGHT)
            return null;
        int x = 0;
        for (Tab tab : Tab.values()) {
            int w = width(font, tab, maxWidth);
            if (mx >= x && mx < x + w)
                return tab;
            x += w;
        }
        return null;
    }

    private static int width(Font font, Tab tab, int maxWidth) {
        return Math.min(font.width(tab.label) + 16, maxWidth / Tab.values().length);
    }

    /** The 16x16 button on the terminal's toolbar. */
    static Button button(Runnable onPress) {
        return ToolbarButton.create(0, 0, "gui.twinstar.network.open", onPress, ICON, "gui.twinstar.network.open.tooltip");
    }

    /** For the terminal mixin. */
    public static Button toolbarButton(Supplier<Screen> back, Supplier<Map<AEKey, Long>> stored) {
        return button(() -> new TerminalTabs(back, stored.get()).openLast());
    }
}
