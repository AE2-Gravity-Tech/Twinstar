package com.lumina.twinstar.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.lumina.twinstar.monitor.Transfers;
import com.lumina.twinstar.platform.ProviderInputs;
import com.lumina.twinstar.platform.PushFit;
import com.lumina.twinstar.usage.TransferSites;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Arrays;

/** The monitor's view of a pattern provider: when it pushes a run's materials, that is what the provider sent. */
@Mixin(value = PatternProviderLogic.class, remap = false)
public abstract class PatternProviderLogicMixin implements com.lumina.twinstar.usage.ProviderBlock, ProviderInputs.Owner {
    @Unique
    private ProviderInputs twinstar$buffer;

    @Override
    public ProviderInputs twinstar$inputs() {
        if (twinstar$buffer == null)
            twinstar$buffer = new ProviderInputs();
        return twinstar$buffer;
    }

    // Retire the array before any machine sees it, even if it rejects this push.
    @Inject(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/api/implementations/blockentities/ICraftingMachine;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;Lnet/minecraft/core/Direction;)Z"),
            require = 1, remap = false)
    private void twinstar$handOff(IPatternDetails pattern, KeyCounter[] inputs, CallbackInfoReturnable<Boolean> cir) {
        if (twinstar$buffer != null)
            twinstar$buffer.handedToMachine(inputs);
    }

    // The last question before materials move into the block beside it.
    @ModifyExpressionValue(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/helpers/patternprovider/PatternProviderLogic;adapterAcceptsAll(Lappeng/helpers/patternprovider/PatternProviderTarget;[Lappeng/api/stacks/KeyCounter;)Z"),
            remap = false)
    private boolean twinstar$fits(boolean accepts, IPatternDetails pattern, KeyCounter[] inputs) {
        return accepts && PushFit.fits(pattern, inputs, host.getBlockEntity());
    }

    @Shadow
    @Final
    private PatternProviderLogicHost host;

    @Override
    public net.minecraft.world.level.block.entity.BlockEntity twinstar$block() {
        return host.getBlockEntity();
    }

    @WrapMethod(method = "pushPattern")
    private boolean twinstar$pushed(IPatternDetails pattern, KeyCounter[] inputHolder, Operation<Boolean> original) {
        ProviderInputs buffer = twinstar$buffer;
        if (buffer != null && buffer.owns(inputHolder)) {
            boolean pushed = original.call(pattern, inputHolder);
            if (pushed && inputHolder.length > 0) {
                var place = TransferSites.placeOf(host.getBlockEntity());
                for (int i = 0; i < inputHolder.length; i++)
                    TransferSites.sentFrom(place, null, buffer.key(i), buffer.amount(i), Transfers.PROVIDER);
            }
            return pushed;
        }
        // what is pushed is what the holder has before the call
        AEKey[] keys = new AEKey[inputHolder.length];
        long[] amounts = new long[inputHolder.length];
        int count = 0;
        for (KeyCounter counter : inputHolder) {
            if (counter == null)
                continue;
            for (var e : counter) {
                // Substitutions can put more than one key in a slot.
                if (count == keys.length) {
                    keys = Arrays.copyOf(keys, count * 2);
                    amounts = Arrays.copyOf(amounts, count * 2);
                }
                keys[count] = e.getKey();
                amounts[count++] = e.getLongValue();
            }
        }
        boolean pushed = original.call(pattern, inputHolder);
        if (pushed && count > 0) {
            var place = TransferSites.placeOf(host.getBlockEntity());
            for (int i = 0; i < count; i++)
                TransferSites.sentFrom(place, null, keys[i], amounts[i], Transfers.PROVIDER);
        }
        return pushed;
    }
}
