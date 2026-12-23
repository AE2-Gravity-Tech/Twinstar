package com.lumina.twinstar.platform;

import com.lumina.twinstar.algorithm.execution.*;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.helpers.patternprovider.PatternProviderLogic;
import com.lumina.twinstar.metrics.Alloc;
import com.lumina.twinstar.metrics.DispatchMeter;
import com.lumina.twinstar.port.PatternSite;
import com.lumina.twinstar.port.PatternSites;
import com.lumina.twinstar.port.Power;
import appeng.api.stacks.AEKey;
import com.lumina.bridge.key.Key;
import com.lumina.bridge.key.Keys;
import com.lumina.twinstar.port.MachineStorage;
import com.lumina.twinstar.port.World;
import com.lumina.twinstar.port.WorldActions;
import com.lumina.bridge.Face;
import com.lumina.bridge.Pos;
import com.lumina.bridge.Positions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The NeoForge 1.21.1 + AE2 side of {@link MachineStorage} and {@link WorldActions}: {@link MachineIO} and
 * {@link WorldIO} for one world. The engine gets them only through the interfaces.
 */
public final class Ae2Adapters {
    private static final java.util.Map<ServerLevel, Ae2World> WORLDS = new java.util.WeakHashMap<>();

    private Ae2Adapters() {
    }

    /** The world of a level (null for none). */
    public static @Nullable World world(@Nullable ServerLevel level) {
        if (level == null)
            return null;
        synchronized (WORLDS) {
            return WORLDS.computeIfAbsent(level, Ae2World::new);
        }
    }

    static MachineStorage storage(ServerLevel level) {
        return new Storage(level);
    }

    static WorldActions actions(ServerLevel level) {
        return new Actions(level);
    }

    /** The crafting providers AE2 offers a pattern to, as sites. */
    public static PatternSites sites(Function<IPatternDetails, Iterable<ICraftingProvider>> providers) {
        return sites(providers, null);
    }

    public static PatternSites sites(Function<IPatternDetails, Iterable<ICraftingProvider>> providers,
                                     @Nullable DispatchMeter meter) {
        return pattern -> {
            if (!(pattern instanceof IPatternDetails details))
                return List.of();
            List<PatternSite> out = new java.util.ArrayList<>();
            if (isPlanningMacro(details)) {
                var member = savedMember(details);
                if (member != null) {
                    for (var provider : providers.apply(member)) {
                        out.add(new SavedLoopSite(provider, member));
                    }
                }
                return out;
            }
            for (ICraftingProvider p : providers.apply(details)) {
                out.add(new Site(p, meter));
            }
            return out;
        };
    }

    public static boolean isPlanningMacro(IPatternDetails pattern) {
        return pattern.getClass().getName().equals(
                "com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails"
        );
    }

    // Jobs saved before macros were excluded still expect net output plus one returned seed.
    // Only a single real recipe with exactly that physical result can satisfy the saved task.
    private static @Nullable IPatternDetails savedMember(IPatternDetails macro) {
        try {
            var members = (List<?>) macro.getClass().getMethod("memberPatterns").invoke(macro);
            if (members.size() != 1 || !(members.getFirst() instanceof IPatternDetails member)
                    || isPlanningMacro(member)) {
                return null;
            }
            var expected = new HashMap<AEKey, Long>();
            for (var product : macro.getOutputs()) {
                expected.merge(product.what(), product.amount(), Math::addExact);
            }
            for (var slot : macro.getInputs()) {
                var options = slot.getPossibleInputs();
                if (options.length != 1) {
                    return null;
                }
                var key = options[0].what();
                var rest = slot.getRemainingKey(key);
                if (rest != null) {
                    if (!rest.equals(key) || options[0].amount() != 1) {
                        return null;
                    }
                    expected.merge(key, slot.getMultiplier(), Math::addExact);
                }
            }
            var actual = new HashMap<AEKey, Long>();
            for (var product : member.getOutputs()) {
                actual.merge(product.what(), product.amount(), Math::addExact);
            }
            return actual.equals(expected) ? member : null;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }

    private record SavedLoopSite(ICraftingProvider provider, IPatternDetails member) implements PatternSite {
        @Override
        public int priority() {
            return provider.getPatternPriority();
        }

        @Override
        public boolean isBusy() {
            return provider.isBusy();
        }

        @Override
        public boolean isHub() {
            return provider instanceof com.lumina.twinstar.host.ITwinStarHost;
        }

        @Override
        public boolean push(Object pattern, List<Map<Key, Long>> inputs) {
            // The macro puts seeds first. Reorder by key into the member's actual slot order.
            var available = new HashMap<AEKey, Long>();
            var slots = member.getInputs();
            var counters = new KeyCounter[slots.length];
            try {
                for (var input : inputs) {
                    if (input == null || input.size() != 1) {
                        return false;
                    }
                    input.forEach((key, amount) -> available.merge(ae(key), amount, Math::addExact));
                }
                for (int i = 0; i < slots.length; i++) {
                    var options = slots[i].getPossibleInputs();
                    if (options.length != 1 || slots[i].getRemainingKey(options[0].what()) != null) {
                        return false;
                    }
                    var key = options[0].what();
                    long amount = Math.multiplyExact(options[0].amount(), slots[i].getMultiplier());
                    if (amount <= 0 || available.getOrDefault(key, 0L) < amount) {
                        return false;
                    }
                    available.put(key, available.get(key) - amount);
                    counters[i] = new KeyCounter();
                    counters[i].add(key, amount);
                }
            } catch (ArithmeticException overflow) {
                return false;
            }
            return available.values().stream().allMatch(n -> n == 0) && provider.pushPattern(member, counters);
        }
    }

    public static Power power(IEnergySource source) {
        return (amount, simulate) -> source.extractAEPower(amount, simulate ? Actionable.SIMULATE : Actionable.MODULATE,
                PowerMultiplier.CONFIG);
    }

    /** Equal by provider, so the engine's per-site records find it again. */
    private record Site(ICraftingProvider provider, @Nullable DispatchMeter meter) implements PatternSite {
        public int priority() {
            return provider.getPatternPriority();
        }

        public boolean isBusy() {
            return provider.isBusy();
        }

        public boolean isHub() {
            return provider instanceof com.lumina.twinstar.host.ITwinStarHost;
        }

        @Override
        public ReusableBatch prepareReusable(Object pattern, long wanted) {
            return com.lumina.twinstar.api.PushBatchers.prepareReusable(provider, (IPatternDetails) pattern, wanted);
        }

        public long maxRuns(Object pattern, long wanted) {
            return com.lumina.twinstar.api.PushBatchers.maxRuns(provider, (IPatternDetails) pattern, wanted);
        }

        private static final boolean REUSE = Boolean.parseBoolean(System.getProperty("twinstar.reuseCounters", "true"));

        private @Nullable ProviderInputs borrow(Object pattern, long runs, int size) {
            if (!REUSE || runs != 1 || provider.getClass() != PatternProviderLogic.class
                    || pattern.getClass() != AEProcessingPattern.class || !(provider instanceof ProviderInputs.Owner owner))
                return null;
            ProviderInputs buffer = owner.twinstar$inputs();
            return buffer.begin(size) ? buffer : null;
        }

        private boolean sendBorrowed(Object pattern, ProviderInputs buffer, long before) {
            long ready = meter == null ? 0 : Alloc.threadBytes();
            boolean taken = provider.pushPattern((IPatternDetails) pattern, buffer.counters());
            if (meter != null) {
                meter.push(ready - before, Alloc.since(ready), taken, 1);
                if (buffer.reused())
                    meter.reused();
            }
            return taken;
        }

        @Override
        public boolean pushFixed(Object pattern, Key[] keys, long[] amounts, long runs) {
            return pushFixedRuns(pattern, keys, amounts, runs) == runs;
        }

        @Override
        public long pushFixedRuns(Object pattern, Key[] keys, long[] amounts, long runs) {
            long before = meter == null ? 0 : Alloc.threadBytes();
            ProviderInputs buffer = borrow(pattern, runs, keys.length);
            if (buffer != null) {
                boolean completed = false;
                try {
                    for (int i = 0; i < keys.length; i++)
                        buffer.set(i, ae(keys[i]), amounts[i]);
                    boolean taken = sendBorrowed(pattern, buffer, before);
                    if (!taken)
                        keepLeft(pattern, keys, amounts, buffer.counters(), runs);
                    completed = true;
                    return taken ? runs : 0;
                } finally {
                    buffer.end(completed);
                }
            }
            KeyCounter[] counters = new KeyCounter[keys.length];
            for (int i = 0; i < counters.length; i++) {
                counters[i] = new KeyCounter();
                counters[i].add(ae(keys[i]), amounts[i]);
            }
            long ready = meter == null ? 0 : Alloc.threadBytes();
            long took = com.lumina.twinstar.api.PushBatchers.pushRuns(provider, (IPatternDetails) pattern, counters, runs);
            if (took <= 0)
                keepLeft(pattern, keys, amounts, counters, runs);
            if (meter != null)
                meter.push(ready - before, Alloc.since(ready), took > 0, runs);
            return took;
        }

        /**
         * A machine may take materials out of the counters and still refuse the run. AE2's own CPUs then put back what is left in
         * them, no more; giving back the whole run would make those materials twice. A batch is its batcher's business.
         */
        private void keepLeft(Object pattern, Key[] keys, long[] amounts, KeyCounter[] counters, long runs) {
            if (runs != 1)
                return;
            for (int i = 0; i < keys.length; i++) {
                long left = PushFit.left(provider, (IPatternDetails) pattern, counters[i], ae(keys[i]), amounts[i]);
                amounts[i] = left;
            }
        }

        private void keepLeft(Object pattern, List<Map<Key, Long>> inputs, KeyCounter[] counters, long runs) {
            if (runs != 1)
                return;
            for (int i = 0; i < counters.length; i++)
                if (inputs.get(i) != null)
                    for (Map.Entry<Key, Long> e : inputs.get(i).entrySet())
                        e.setValue(PushFit.left(provider, (IPatternDetails) pattern, counters[i], ae(e.getKey()), e.getValue()));
        }

        private static boolean singleKeys(List<Map<Key, Long>> inputs) {
            for (int i = 0; i < inputs.size(); i++)
                if (inputs.get(i) == null || inputs.get(i).size() != 1)
                    return false;
            return true;
        }

        public boolean push(Object pattern, List<Map<Key, Long>> inputs) {
            return push(pattern, inputs, 1);
        }

        public boolean push(Object pattern, List<Map<Key, Long>> inputs, long runs) {
            return pushRuns(pattern, inputs, runs) == runs;
        }

        @Override
        public long pushRuns(Object pattern, List<Map<Key, Long>> inputs, long runs) {
            long before = meter == null ? 0 : Alloc.threadBytes();
            // Single substitutes can change between pushes. Mixed and virtual slots keep
            // the original representation, including the distinction between null and empty.
            if (REUSE && runs == 1 && singleKeys(inputs)) {
                ProviderInputs buffer = borrow(pattern, runs, inputs.size());
                if (buffer != null) {
                    boolean completed = false;
                    try {
                        for (int i = 0; i < inputs.size(); i++) {
                            var entry = inputs.get(i).entrySet().iterator().next();
                            buffer.set(i, ae(entry.getKey()), entry.getValue());
                        }
                        boolean taken = sendBorrowed(pattern, buffer, before);
                        if (!taken)
                            keepLeft(pattern, inputs, buffer.counters(), runs);
                        completed = true;
                        return taken ? runs : 0;
                    } finally {
                        buffer.end(completed);
                    }
                }
            }
            KeyCounter[] counters = new KeyCounter[inputs.size()];
            for (int i = 0; i < counters.length; i++) {
                Map<Key, Long> slot = inputs.get(i);
                if (slot == null)
                    continue;
                KeyCounter counter = new KeyCounter();
                for (Map.Entry<Key, Long> e : slot.entrySet())
                    counter.add(ae(e.getKey()), e.getValue());
                counters[i] = counter;
            }
            long ready = meter == null ? 0 : Alloc.threadBytes();
            long took = com.lumina.twinstar.api.PushBatchers.pushRuns(provider, (IPatternDetails) pattern, counters, runs);
            if (took <= 0)
                keepLeft(pattern, inputs, counters, runs);
            if (meter != null)
                meter.push(ready - before, Alloc.since(ready), took > 0, runs);
            return took;
        }
    }

    // ---- Key <-> AE2 key ----

    private static AEKey ae(Key key) {
        return Keys.toAe(key);
    }

    private static AEItemKey aeItem(Key key) {
        return key.handle(AEItemKey.class);
    }

    private static Set<AEKey> aeSet(Set<Key> keys) {
        Set<AEKey> out = new HashSet<>();
        for (Key k : keys)
            out.add(ae(k));
        return out;
    }

    private static BiConsumer<AEKey, Long> wrap(BiConsumer<Key, Long> sink) {
        return (k, n) -> sink.accept(Keys.of(k), n);
    }

    private static BlockPos mc(Pos pos) {
        return Positions.toMc(pos);
    }

    private static Direction mc(Face face) {
        return Positions.toMc(face);
    }

    private static List<@Nullable Direction> mcFaces(List<@Nullable Face> faces) {
        List<@Nullable Direction> out = new java.util.ArrayList<>(faces.size());
        for (Face f : faces)
            out.add(f == null ? null : Positions.toMc(f));
        return out;
    }

    private record Storage(ServerLevel level) implements MachineStorage {
        public boolean hasItemStorage(Pos pos) {
            return !MachineIO.itemHandlers(level, mc(pos)).isEmpty();
        }

        public long insert(Pos pos, List<@Nullable Face> faces, Key key, long amount) {
            return MachineIO.insert(level, mc(pos), mcFaces(faces), ae(key), amount);
        }

        public long retrieve(Pos pos, Key key, long amount, BiConsumer<Key, Long> taken) {
            return MachineIO.retrieve(level, mc(pos), aeItem(key), amount, wrap(taken));
        }

        public void extractOutputs(Pos pos, Set<Key> wantOther, Set<Key> keep, Set<Key> products, BiConsumer<Key, Long> taken) {
            MachineIO.extractOutputs(level, mc(pos), aeSet(wantOther), aeSet(keep), aeSet(products), wrap(taken));
        }

        public boolean holdsAny(Pos pos, Set<Key> keys) {
            return MachineIO.holdsAny(level, mc(pos), aeSet(keys));
        }

        public void forget(Pos pos) {
            MachineIO.forget(level, mc(pos));
        }

        public String describe(Pos pos) {
            return MachineIO.describe(level, mc(pos));
        }

        public String contentsAt(Pos pos) {
            return MachineIO.contentsAt(level, mc(pos));
        }

        public String describeInsert(Pos pos, List<@Nullable Face> faces, Key key, long amount) {
            return MachineIO.describeInsert(level, mc(pos), mcFaces(faces), ae(key), amount);
        }
    }

    private record Actions(ServerLevel level) implements WorldActions {
        public long rightClick(Pos pos, Face face, Key key, long amount, BiConsumer<Key, Long> stray) {
            return WorldIO.rightClick(level, mc(pos), mc(face), aeItem(key), amount, wrap(stray));
        }

        public @Nullable Key useTool(Pos pos, Face face, Key tool, BiConsumer<Key, Long> stray) {
            AEItemKey back = WorldIO.useTool(level, mc(pos), mc(face), aeItem(tool), wrap(stray));
            return back == null ? null : Keys.of(back);
        }

        public void emptyClick(Pos pos, Face face, BiConsumer<Key, Long> stray) {
            WorldIO.emptyClick(level, mc(pos), mc(face), wrap(stray));
        }

        public long insertViaGui(Pos pos, Face face, Key key, long amount, int onlySlot,
                                 BiConsumer<Key, Long> stray) {
            return WorldIO.insertViaGui(level, mc(pos), mc(face), aeItem(key), amount, onlySlot, wrap(stray));
        }

        public long extractViaGui(Pos pos, Face face, Map<Key, Integer> products,
                                  BiConsumer<Key, Long> taken, BiConsumer<Key, Long> stray) {
            Map<AEKey, Integer> ae = new HashMap<>();
            products.forEach((k, v) -> ae.put(ae(k), v));
            return WorldIO.extractViaGui(level, mc(pos), mc(face), ae, wrap(taken), wrap(stray));
        }

        public Pos front(Pos pos, Face interfaceFace, int distance) {
            return Positions.of(WorldIO.front(level, mc(pos), mc(interfaceFace), distance));
        }

        public long place(Pos cell, Key key) {
            return WorldIO.place(level, mc(cell), aeItem(key));
        }

        public long drop(Pos cell, Key key, long amount) {
            return WorldIO.drop(level, mc(cell), aeItem(key), amount);
        }

        public boolean holdsAny(Pos cell, Set<Key> keys) {
            return WorldIO.holdsAny(level, mc(cell), aeSet(keys));
        }

        public boolean isBlockItem(Key key) {
            return aeItem(key).getItem() instanceof net.minecraft.world.item.BlockItem;
        }

        public void pickUp(Pos cell, Predicate<Key> wanted, BiConsumer<Key, Long> taken) {
            WorldIO.pickUp(level, mc(cell), k -> wanted.test(Keys.of(k)), wrap(taken));
        }

        public String lastClick() {
            return WorldIO.lastClick;
        }
    }
}
