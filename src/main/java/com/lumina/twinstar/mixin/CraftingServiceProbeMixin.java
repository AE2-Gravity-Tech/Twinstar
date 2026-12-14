package com.lumina.twinstar.mixin;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.IGrid;
import com.lumina.twinstar.cpu.TwinStarCpu;
import com.lumina.twinstar.service.TwinStarService;
import appeng.me.service.CraftingService;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import com.lumina.twinstar.service.EngineLog;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Runs first (priority 1) so no other mod's hook on submitJob can answer for a plan of the hub before it is started; also logs the call for debugging. When a plan of the hub is
 * made and nothing starts, this tells whether the requester never asked to start it or another mod answered for AE2.
 */
@Mixin(value = CraftingService.class, priority = 1, remap = false)
public abstract class CraftingServiceProbeMixin {
    @Shadow
    @Final
    private IGrid grid;

    @Inject(method = "submitJob", at = @At("HEAD"))
    private void twinstar$probe(ICraftingPlan job, ICraftingRequester requester, ICraftingCPU target, boolean prioritizePower,
                                IActionSource src, CallbackInfoReturnable<ICraftingSubmitResult> cir) {
        EngineLog.submitProbe(job, target, requester, src);
        try {
            var service = (com.lumina.twinstar.service.TwinStarService) grid.getService(com.lumina.twinstar.api.ITwinStarService.class);
            EngineLog.submitProbeDetail(job, service != null && service.isOurPlan(job), service != null && service.hasHub());
        } catch (RuntimeException | LinkageError e) {
            EngineLog.submitProbeDetail(job, e);
        }
    }
    /**
     * Our plans run on the hub (picked or not); a plan AE2 made cannot be run by the hub and is
     * refused when the hub is picked, never crashed on.
     */
    @Inject(method = "submitJob", at = @At("HEAD"), cancellable = true)
    private void twinstar$submitJob(
            ICraftingPlan job,
            ICraftingRequester requestingMachine,
            ICraftingCPU target,
            boolean prioritizePower,
            IActionSource src,
            CallbackInfoReturnable<ICraftingSubmitResult> cir
    ) {
        var service = twinstar$service();
        boolean ours = service.isOurPlan(job);
        if (ours)
            com.lumina.twinstar.service.EngineLog.submitReceived(target, src);
        if (target instanceof TwinStarCpu c && service.hasCpu(c)) {
            ICraftingSubmitResult result = ours ? service.submit(job, requestingMachine, src) : TwinStarService.wrongEngine(src, false);
            com.lumina.twinstar.service.EngineLog.submitRefused(job, result, src);
            cir.setReturnValue(result);
        } else if (ours) {
            if (target == null && service.hasHub()) {
                ICraftingSubmitResult result = service.submit(job, requestingMachine, src);
                com.lumina.twinstar.service.EngineLog.submitRefused(job, result, src);
                cir.setReturnValue(result);
            }
            else
                cir.setReturnValue(TwinStarService.wrongEngine(src, true));
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private com.lumina.twinstar.service.TwinStarService twinstar$service() {
        return (com.lumina.twinstar.service.TwinStarService) grid.getService(com.lumina.twinstar.api.ITwinStarService.class);
    }
}
