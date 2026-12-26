package com.lumina.twinstar.client.jei;

import appeng.api.integrations.jei.IngredientConverter;
import appeng.api.integrations.jei.IngredientConverters;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import com.lumina.twinstar.Twinstar;
import com.lumina.twinstar.client.KeyForms;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.forge.ForgeTypes;
import mezz.jei.api.ingredients.IIngredientType;
import net.minecraftforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

/**
 * What JEI shows an AE2 key as. For keys that are neither items nor fluids (Mekanism's chemicals) this asks the converters
 * other mods register with AE2.
 */
final class JeiKeys {
    /** An ingredient and what JEI calls its kind. */
    record Shown<T>(IIngredientType<T> type, T ingredient) {
    }

    private JeiKeys() {
    }

    static @Nullable Shown<?> shown(AEKey key) {
        if (key instanceof AEItemKey item)
            return new Shown<>(VanillaTypes.ITEM_STACK, item.toStack());
        if (key instanceof AEFluidKey fluid)
            return new Shown<>(ForgeTypes.FLUID_STACK, fluid.toStack(FluidType.BUCKET_VOLUME));
        var item = KeyForms.itemOf(key);
        return item.isEmpty() ? converted(new GenericStack(key, Math.max(1, key.getAmountPerUnit()))) : new Shown<>(VanillaTypes.ITEM_STACK, item);
    }

    private static @Nullable Shown<?> converted(GenericStack stack) {
        try {
            for (IngredientConverter<?> converter : IngredientConverters.getConverters()) {
                Shown<?> shown = by(converter, stack);
                if (shown != null)
                    return shown;
            }
        } catch (RuntimeException | LinkageError e) {
            Twinstar.LOGGER.debug("[雙星] {} 無法轉成 JEI 的材料", stack.what(), e);
        }
        return null;
    }

    private static <T> @Nullable Shown<T> by(IngredientConverter<T> converter, GenericStack stack) {
        T ingredient = converter.getIngredientFromStack(stack);
        return ingredient == null ? null : new Shown<>(converter.getIngredientType(), ingredient);
    }
}
