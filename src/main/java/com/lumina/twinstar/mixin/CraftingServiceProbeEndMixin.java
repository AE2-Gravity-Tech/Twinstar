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

/** Debug log only: the answer AE2's submit finally gives for a plan of the hub (applied last, so it also sees early returns of other mods). */
@Mixin(value = CraftingService.class, priority = 999_999, remap = false)
public abstract class CraftingServiceProbeEndMixin {
    @Inject(method = "submitJob", at = @At("RETURN"))
    private void twinstar$end(ICraftingPlan job, ICraftingRequester requester, ICraftingCPU target, boolean prioritizePower,
                              IActionSource src, CallbackInfoReturnable<ICraftingSubmitResult> cir) {
        EngineLog.submitStage("結果", job, cir.getReturnValue());
    }
}
