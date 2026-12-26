package com.lumina.twinstar.client.jei;

import com.lumina.twinstar.client.hover.HoverKeys;
import com.lumina.twinstar.client.hover.KeyHit;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGlobalGuiHandler;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Tells JEI which material our hand-drawn screens show under the mouse, so JEI's keys (A: bookmark,
 * R and U: recipes and uses) work there as on an item in a slot. Items and fluids only: JEI knows no other kind.
 */
final class JeiKeyHover implements IGlobalGuiHandler {
    @Override
    public Collection<Rect2i> getGuiExtraAreas() {
        // JEI only listens to a screen's mouse when it has an area: a full-screen plain screen is all area
        Screen screen = Minecraft.getInstance().screen;
        if (HoverKeys.isPlainKeyScreen(screen))
            return List.of(new Rect2i(0, 0, screen.width, screen.height));
        return List.of();
    }

    @Override
    public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory,
                                                                                         double mouseX, double mouseY) {
        KeyHit hit = HoverKeys.at(Minecraft.getInstance().screen, mouseX, mouseY);
        if (hit == null)
            return Optional.empty();
        Rect2i area = new Rect2i(hit.x(), hit.y(), hit.w(), hit.h());
        JeiKeys.Shown<?> shown = JeiKeys.shown(hit.key());
        return shown == null ? Optional.empty() : clickable(factory, shown, area);
    }

    private static <T> Optional<IClickableIngredient<T>> clickable(IClickableIngredientFactory factory, JeiKeys.Shown<T> shown, Rect2i area) {
        return factory.createBuilder(shown.type(), shown.ingredient()).buildWithArea(area);
    }
}
