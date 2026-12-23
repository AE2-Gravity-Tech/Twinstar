package com.lumina.twinstar.client.jei;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IBookmarkManager;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/**
 * JEI side of {@link com.lumina.twinstar.client.Bookmarks}: JEI's public bookmark manager where it exists (late JEI 15.x and newer).
 * Older JEI 15 builds (15.20, 15.49 – the ones GregTech Leisure ships) have no such manager, so for them this goes to the
 * bookmark list behind the bookmark overlay instead; if that is not there either, the reflection fails and
 * {@code Bookmarks} turns this side off. Only loaded when JEI is there.
 */
public final class JeiBookmarks {
    private JeiBookmarks() {
    }

    public static boolean ready() {
        return JeiCollector.runtime != null;
    }

    /** The keys that were new in the bookmarks (items and fluids; other keys have no JEI form). */
    public static Set<AEKey> add(Collection<AEKey> keys) {
        Set<AEKey> added = new LinkedHashSet<>();
        IJeiRuntime rt = JeiCollector.runtime;
        if (rt == null)
            return added;
        IIngredientManager ingredients = rt.getIngredientManager();
        if (!hasBookmarkManager()) {
            addToList(rt, ingredients, keys, added);
            return added;
        }
        IBookmarkManager manager = rt.getBookmarkManager();
        for (AEKey key : keys) {
            ITypedIngredient<?> ingredient = typed(ingredients, key);
            if (ingredient != null && !manager.contains(ingredient) && manager.add(ingredient))
                added.add(key);
        }
        return added;
    }

    private static boolean hasBookmarkManager() {
        try {
            IJeiRuntime.class.getMethod("getBookmarkManager");
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

    // Old JEI: BookmarkOverlay.bookmarkList is JEI's own list; its add() saves the bookmark file and refreshes the overlay.
    private static void addToList(IJeiRuntime rt, IIngredientManager ingredients, Collection<AEKey> keys, Set<AEKey> added) {
        try {
            Object overlay = rt.getBookmarkOverlay();
            Field listField = overlay.getClass().getDeclaredField("bookmarkList");
            listField.setAccessible(true);
            Object list = listField.get(overlay);
            Class<?> bookmarkType = Class.forName("mezz.jei.gui.bookmarks.IBookmark");
            Method create = Class.forName("mezz.jei.gui.bookmarks.IngredientBookmark")
                    .getMethod("create", ITypedIngredient.class, IIngredientManager.class);
            Method contains = list.getClass().getMethod("contains", bookmarkType);
            Method add = list.getClass().getMethod("add", bookmarkType);
            for (AEKey key : keys) {
                ITypedIngredient<?> ingredient = typed(ingredients, key);
                if (ingredient == null)
                    continue;
                Object bookmark = create.invoke(null, ingredient, ingredients);
                if (!(Boolean) contains.invoke(list, bookmark) && (Boolean) add.invoke(list, bookmark))
                    added.add(key);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("old JEI bookmark list not found", e);
        }
    }

    private static @Nullable ITypedIngredient<?> typed(IIngredientManager ingredients, AEKey key) {
        Optional<? extends ITypedIngredient<?>> typed = Optional.empty();
        if (key instanceof AEItemKey item)
            typed = ingredients.createTypedIngredient(VanillaTypes.ITEM_STACK, item.toStack());
        else if (key instanceof AEFluidKey fluid)
            typed = ingredients.createTypedIngredient(ForgeTypes.FLUID_STACK, fluid.toStack(FluidType.BUCKET_VOLUME));
        else {
            var shown = com.lumina.twinstar.client.KeyForms.itemOf(key);
            if (!shown.isEmpty())
                typed = ingredients.createTypedIngredient(VanillaTypes.ITEM_STACK, shown);
        }
        return typed.orElse(null);
    }
}
