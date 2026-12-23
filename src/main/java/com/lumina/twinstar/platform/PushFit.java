package com.lumina.twinstar.platform;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.pattern.AEProcessingPattern;
import com.lumina.twinstar.Twinstar;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Whether AE2 can hand a processing pattern's materials to the block beside a provider. A CPU sends what the pattern's
 * getInputs() asks for, but AE2 hands over the slots as encoded, and throws - stopping the server, with part of the
 * materials already in the machine - when one is not among what was sent. That happens when a machine asked before
 * took some, or another mod changed either, so the run is refused before anything moves and the materials stay with the job.
 */
public final class PushFit {
    /** Told once each. Server thread only. */
    private static final Set<AEItemKey> WARNED = new HashSet<>();
    private static final Set<AEItemKey> KEPT = new HashSet<>();

    private PushFit() {
    }

    public static boolean fits(IPatternDetails details, KeyCounter[] inputs, @Nullable BlockEntity provider) {
        // with no material in two slots AE2 passes on what it was given and checks nothing
        if (!(details instanceof AEProcessingPattern pattern))
            return true;
        GenericStack[] sparse = pattern.getSparseInputs();
        if (sparse.length == pattern.getInputs().length)
            return true;
        try {
            // the pattern's own way of handing over, into nothing: mods that match materials loosely change it there
            pattern.pushInputsToExternalInventory(inputs, (what, amount) -> {
            });
            return true;
        } catch (RuntimeException e) {
            if (WARNED.add(pattern.getDefinition()))
                Twinstar.LOGGER.error("[twinstar] refused to push a pattern whose inputs do not match its encoded slots ({}). "
                                + "Provider {}. Pattern {} ({}), encoded slots {}, asks for {}, was given {}",
                        e.getMessage(), place(provider), pattern.getDefinition(), pattern.getClass().getName(), Arrays.toString(sparse),
                        asked(pattern), given(inputs));
            return false;
        }
    }

    /** How much of {@code sent} a refused run left in its counter; says once per pattern where some was kept. */
    static long left(ICraftingProvider provider, IPatternDetails details, KeyCounter counter, AEKey what, long sent) {
        long left = counter == null ? 0 : Math.max(0, Math.min(sent, counter.get(what)));
        if (left < sent && KEPT.add(details.getDefinition())) {
            var block = provider instanceof com.lumina.twinstar.usage.ProviderBlock hosted ? hosted.twinstar$block() : null;
            Twinstar.LOGGER.error("[twinstar] a machine refused a run but kept {} x {} of it. Provider {} {}, pattern {} ({})",
                    sent - left, what, provider.getClass().getName(), place(block),
                    details.getDefinition(), details.getClass().getName());
        }
        return left;
    }

    /** Where a provider is and what stands around it: one of those is the machine to look at. */
    private static String place(@Nullable BlockEntity provider) {
        if (provider == null || provider.getLevel() == null)
            return "at an unknown place";
        List<String> around = new ArrayList<>();
        for (Direction side : Direction.values())
            around.add(side.getName() + "=" + BuiltInRegistries.BLOCK.getKey(
                    provider.getLevel().getBlockState(provider.getBlockPos().relative(side)).getBlock()));
        return "at " + provider.getBlockPos().toShortString() + " in " + provider.getLevel().dimension().location() + ", beside " + around;
    }

    private static List<String> asked(IPatternDetails pattern) {
        List<String> out = new ArrayList<>();
        for (IPatternDetails.IInput in : pattern.getInputs())
            out.add(in.getClass().getName() + " " + in.getMultiplier() + " x " + Arrays.toString(in.getPossibleInputs()));
        return out;
    }

    private static List<String> given(KeyCounter[] inputs) {
        List<String> out = new ArrayList<>();
        for (KeyCounter counter : inputs)
            if (counter != null)
                for (var e : counter)
                    out.add(e.getLongValue() + " x " + e.getKey());
        return out;
    }
}
