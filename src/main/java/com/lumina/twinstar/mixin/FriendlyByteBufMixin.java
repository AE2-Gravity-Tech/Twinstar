package com.lumina.twinstar.mixin;

import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * 1.20.1 sends a stack's count as one byte, so a large dropped stack would reach the client cut off (a multiple of 256 as
 * nothing at all). The client only shows it, so the largest the byte holds will do.
 */
@Mixin(FriendlyByteBuf.class)
public abstract class FriendlyByteBufMixin {
    // a Forge method calling a netty one: neither name is obfuscated. Not required: a mod that widens the count replaces it
    @ModifyArg(method = "writeItemStack", remap = false, require = 0, at = @At(value = "INVOKE", remap = false,
            target = "Lnet/minecraft/network/FriendlyByteBuf;writeByte(I)Lio/netty/buffer/ByteBuf;"))
    private int twinstar$fitCount(int count) {
        return Math.min(count, Byte.MAX_VALUE);
    }
}
