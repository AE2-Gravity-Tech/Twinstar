package com.lumina.twinstar.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A dropped stack past what the game can save (dropped in bulk, or what a machine made of one): the item is saved with one,
 * the number beside it, and put back together on loading.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMixin {
    private static final String TWINSTAR_COUNT = "twinstarCount";
    /** more than this the game cannot write */
    private static final int TWINSTAR_SAVABLE = 99;

    @Shadow
    public abstract ItemStack getItem();

    @Shadow
    public abstract void setItem(ItemStack stack);

    @WrapOperation(method = "addAdditionalSaveData", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;save(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/Tag;"))
    private Tag twinstar$saveOne(ItemStack stack, HolderLookup.Provider arg, Operation<Tag> original) {
        return original.call(stack.getCount() > TWINSTAR_SAVABLE ? stack.copyWithCount(1) : stack, arg);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void twinstar$saveCount(CompoundTag tag, CallbackInfo ci) {
        if (getItem().getCount() > TWINSTAR_SAVABLE)
            tag.putInt(TWINSTAR_COUNT, getItem().getCount());
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void twinstar$loadCount(CompoundTag tag, CallbackInfo ci) {
        int count = tag.getInt(TWINSTAR_COUNT);
        if (count > TWINSTAR_SAVABLE && !getItem().isEmpty())
            setItem(getItem().copyWithCount(count));
    }
}
