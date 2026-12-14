package com.lumina.twinstar.mixin;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.me.service.CraftingService;
import com.lumina.twinstar.service.EngineLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Debug log only: where in AE2's submit a plan of the hub ends, see {@link CraftingServiceProbeMixin}. */
@Mixin(value = CraftingService.class, priority = 1999, remap = false)
public abstract class CraftingServiceProbeLateMixin {
    @Inject(method = "submitJob", at = @At("HEAD"))
    private void twinstar$late(ICraftingPlan job, ICraftingRequester requester, ICraftingCPU target, boolean prioritizePower,
                               IActionSource src, CallbackInfoReturnable<ICraftingSubmitResult> cir) {
        EngineLog.submitStage("交到我們的鉤子之前", job, null);
    }
}
