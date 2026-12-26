package com.lumina.twinstar.client.jei;

import appeng.api.stacks.AEKey;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IBookmarkManager;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** JEI side of {@link com.lumina.twinstar.client.Bookmarks}: JEI's public bookmark manager. Only loaded when JEI is there. */
public final class JeiBookmarks {
    private JeiBookmarks() {
    }

    public static boolean ready() {
        return JeiCollector.runtime != null;
    }

    /** The keys that were new in the bookmarks (a key JEI has no form for is left out). */
    public static Set<AEKey> add(Collection<AEKey> keys) {
        Set<AEKey> added = new LinkedHashSet<>();
        IJeiRuntime rt = JeiCollector.runtime;
        if (rt == null)
            return added;
        IBookmarkManager manager = rt.getBookmarkManager();
        IIngredientManager ingredients = rt.getIngredientManager();
        for (AEKey key : keys) {
            ITypedIngredient<?> ingredient = typed(ingredients, key);
            if (ingredient != null && !manager.contains(ingredient) && manager.add(ingredient))
                added.add(key);
        }
        return added;
    }

    private static @Nullable ITypedIngredient<?> typed(IIngredientManager ingredients, AEKey key) {
        JeiKeys.Shown<?> shown = JeiKeys.shown(key);
        return shown == null ? null : typed(ingredients, shown);
    }

    private static <T> @Nullable ITypedIngredient<T> typed(IIngredientManager ingredients, JeiKeys.Shown<T> shown) {
        return ingredients.createTypedIngredient(shown.type(), shown.ingredient(), true).orElse(null);
    }
}
