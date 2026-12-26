package com.lumina.twinstar.client.jei;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.lumina.twinstar.Twinstar;
import com.lumina.twinstar.client.KeyForms;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.neoforge.NeoForgeTypes;
import net.neoforged.neoforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.List;

/**
 * What JEI shows an AE2 key as. For keys that are neither items nor fluids (Mekanism's chemicals) this asks the converters
 * other mods register with AE2 JEI Integration, by reflection so that mod stays optional; without it JEI cannot be told of them.
 */
final class JeiKeys {
    private static final String API = "tamaized.ae2jeiintegration.api.integrations.jei.";
    private static boolean looked;
    private static @Nullable Method converters, type, fromStack;

    /** An ingredient and what JEI calls its kind. */
    record Shown<T>(IIngredientType<T> type, T ingredient) {
    }

    private JeiKeys() {
    }

    static @Nullable Shown<?> shown(AEKey key) {
        if (key instanceof AEItemKey item)
            return new Shown<>(VanillaTypes.ITEM_STACK, item.toStack());
        if (key instanceof AEFluidKey fluid)
            return new Shown<>(NeoForgeTypes.FLUID_STACK, fluid.toStack(FluidType.BUCKET_VOLUME));
        var item = KeyForms.itemOf(key);
        return item.isEmpty() ? converted(new GenericStack(key, Math.max(1, key.getAmountPerUnit()))) : new Shown<>(VanillaTypes.ITEM_STACK, item);
    }

    private static void look() {
        looked = true;
        try {
            Class<?> converter = Class.forName(API + "IngredientConverter");
            type = converter.getMethod("getIngredientType");
            fromStack = converter.getMethod("getIngredientFromStack", GenericStack.class);
            converters = Class.forName(API + "IngredientConverters").getMethod("getConverters");
        } catch (ClassNotFoundException e) {
            // AE2 JEI Integration is not installed
        } catch (ReflectiveOperationException | LinkageError e) {
            Twinstar.LOGGER.warn("[雙星] 這個版本的 AE2 JEI Integration 沒有預期的介面，化學品等材料無法加入書籤：{}", e.toString());
        }
    }

    @SuppressWarnings("unchecked")
    private static @Nullable Shown<?> converted(GenericStack stack) {
        if (!looked)
            look();
        if (converters == null)
            return null;
        try {
            for (Object converter : (List<?>) converters.invoke(null)) {
                Object ingredient = fromStack.invoke(converter, stack);
                if (ingredient != null)
                    return new Shown<>((IIngredientType<Object>) type.invoke(converter), ingredient);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Twinstar.LOGGER.debug("[雙星] {} 無法轉成 JEI 的材料", stack.what(), e);
        }
        return null;
    }
}
