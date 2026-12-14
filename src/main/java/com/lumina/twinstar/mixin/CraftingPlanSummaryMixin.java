package com.lumina.twinstar.mixin;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.crafting.CraftingPlan;
import appeng.menu.me.crafting.CraftingPlanSummary;
import com.lumina.twinstar.algorithm.ae2.PlanWrapper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * AE2's confirm screen only needs the plan's interface, but other mods hook the summary made from it and cast the plan to AE2's own
 * record (AE2 Crafting Tree does). The summary is therefore made from a plain copy; the menu keeps our plan for the submit.
 */
@Mixin(value = CraftingPlanSummary.class, remap = false)
public abstract class CraftingPlanSummaryMixin {
    @ModifyVariable(method = "fromJob", at = @At("HEAD"), argsOnly = true)
    private static ICraftingPlan twinstar$asAe2Plan(ICraftingPlan job) {
        if (!(job instanceof PlanWrapper))
            return job;
        return new CraftingPlan(job.finalOutput(), job.bytes(), job.simulation(), job.multiplePaths(), job.usedItems(),
                job.emittedItems(), job.missingItems(), job.patternTimes());
    }
}
