package github.formlessdragon.appcompat.bridge.circuitcard;

import ae2.api.config.Actionable;
import ae2.api.config.PatternProviderInsertionMode;
import ae2.api.crafting.IPatternDetails;
import ae2.api.implementations.blockentities.ICraftingMachine;
import ae2.api.implementations.blockentities.PatternContainerGroup;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.GenericStack;
import ae2.api.stacks.KeyCounter;
import ae2.api.upgrades.IUpgradeInventory;
import ae2.helpers.patternprovider.PatternProviderTarget;
import github.formlessdragon.appcompat.AppliedCompatibility;
import gregtech.api.capability.IGhostSlotConfigurable;
import gregtech.api.capability.impl.GhostCircuitItemStackHandler;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.recipes.ingredients.IntCircuitIngredient;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.jetbrains.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.List;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Runtime hardening helpers for {@code ae2gtaddon:circuit_card}:
 * <ul>
 *     <li>Strict ordering ("configure ghost circuit first, then insert items") with backup and
 *     rollback when {@code pushPattern == false} or first {@code MODULATE} insert returns {@code 0}.</li>
 *     <li>Zero mutation during pure probe ({@code Actionable.SIMULATE} or batch multiplier query).</li>
 *     <li>No-circuit pattern reset to {@link GhostCircuitItemStackHandler#NO_CONFIG} ({@code -1},
 *     distinct from circuit {@code 0}) on real push, with full rollback support.</li>
 *     <li>Filtering GT integrated circuit keys from {@code PatternProviderLogic.patternInputs} so
 *     {@code BlockingMode.YES} stays clean.</li>
 * </ul>
 */
public final class CircuitCardRuntimeGuard {

    public static final int NO_CIRCUIT_SENTINEL = GhostCircuitItemStackHandler.NO_CONFIG;
    private static final ResourceLocation CIRCUIT_CARD_ID = new ResourceLocation("ae2gtaddon", "circuit_card");
    private static final String AE2GTADDON_CIRCUIT_PATTERN_CLASS =
        "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails";

    private static final Object MISSING_FIELD_SENTINEL = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> GHOST_HANDLER_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final ReferenceQueue<Object> PENDING_SEND_REF_QUEUE = new ReferenceQueue<>();
    private static final ConcurrentHashMap<WeakIdentityKey, PendingSendCircuitBinding> PENDING_SEND_BINDINGS =
        new ConcurrentHashMap<>();

    private static volatile boolean circuitCardItemResolved;
    private static volatile Item cachedCircuitCardItem;
    private static volatile Predicate<AEKey> circuitKeyMatcherOverride;
    private static volatile Predicate<IPatternDetails> isFilteredOverride;
    private static volatile java.util.function.UnaryOperator<IPatternDetails> unwrapOverride;
    private static volatile java.util.function.UnaryOperator<IPatternDetails> filterOverride;
    private static volatile boolean findCircuitReflectInit;
    private static volatile MethodHandle ae2gtaddonFindCircuitHandle;
    private static volatile MethodHandle ae2gtaddonFilterHandle;
    private static volatile MethodHandle ae2gtaddonIsFilteredHandle;
    private static volatile MethodHandle ae2gtaddonUnwrapHandle;
    private static volatile MethodHandle ae2gtaddonSetActiveHandle;
    private static volatile MethodHandle ae2gtaddonClearActiveHandle;
    private static volatile boolean pushTargetReflectInit;
    private static volatile Method pushTargetSetMachineTargetsMethod;
    private static volatile Method pushTargetSetExternalTargetsMethod;
    private static volatile Method machinePushTargetMachineMethod;
    private static volatile Method machinePushTargetBatchMethod;
    private static volatile Method machinePushTargetDirMethod;
    private static volatile Constructor<?> machinePushTargetCtor;
    private static volatile Method externalTargetDirMethod;
    private static volatile Method externalTargetTargetMethod;
    private static volatile Constructor<?> externalTargetCtor;

    private CircuitCardRuntimeGuard() {
    }

    /**
     * Checks whether the given upgrade inventory contains {@code ae2gtaddon:circuit_card}.
     */
    public static boolean hasCircuitCard(@Nullable final IUpgradeInventory upgrades) {
        if (upgrades == null) {
            return false;
        }
        final Item card = resolveCircuitCardItem();
        if (card == null) {
            return false;
        }
        return upgrades.getInstalledUpgrades(card) > 0;
    }

    /**
     * Returns whether {@code key} represents a GregTech programmed integrated circuit.
     */
    public static boolean isIntegratedCircuitKey(@Nullable final AEKey key) {
        if (key == null) {
            return false;
        }
        final Predicate<AEKey> override = circuitKeyMatcherOverride;
        if (override != null) {
            return override.test(key);
        }
        if (!(key instanceof AEItemKey itemKey)) {
            return false;
        }
        return IntCircuitIngredient.isIntegratedCircuit(itemKey.toStack());
    }

    /**
     * Removes any GregTech integrated circuit keys from {@code patternInputs} (for {@code BlockingMode.YES}).
     */
    public static void removeIntegratedCircuits(@Nullable final Set<AEKey> patternInputs) {
        if (patternInputs == null || patternInputs.isEmpty()) {
            return;
        }
        final Iterator<AEKey> it = patternInputs.iterator();
        while (it.hasNext()) {
            if (isIntegratedCircuitKey(it.next())) {
                it.remove();
            }
        }
    }

    /**
     * Finds the programmed circuit configuration encoded in {@code patternDetails}, preserving
     * compatibility with {@code ae2gtaddon}'s {@code GregTechCircuitPatternDetails} wrapper (whose
     * {@code getInputs()} already stripped the circuit).
     */
    public static OptionalInt findPatternCircuitConfiguration(@Nullable final IPatternDetails patternDetails) {
        if (patternDetails == null) {
            return OptionalInt.empty();
        }
        // If ae2gtaddon wrapped this pattern in GregTechCircuitPatternDetails, ask its own finder
        // so originalInputs (before filtering) are inspected.
        if (AE2GTADDON_CIRCUIT_PATTERN_CLASS.equals(patternDetails.getClass().getName())) {
            final OptionalInt delegated = invokeAe2GtAddonFindCircuit(patternDetails);
            if (delegated != null) {
                return delegated;
            }
        }
        final IPatternDetails.IInput[] inputs = patternDetails.getInputs();
        if (inputs == null) {
            return OptionalInt.empty();
        }
        for (int i = 0; i < inputs.length; i++) {
            final IPatternDetails.IInput input = inputs[i];
            if (input == null) {
                continue;
            }
            final GenericStack[] candidates = input.possibleInputs();
            if (candidates == null) {
                continue;
            }
            for (int j = 0; j < candidates.length; j++) {
                final GenericStack candidate = candidates[j];
                if (candidate == null) {
                    continue;
                }
                final AEKey what = candidate.what();
                if (isIntegratedCircuitKey(what)) {
                    if (what instanceof AEItemKey itemKey) {
                        final ItemStack stack = itemKey.toStack();
                        if (IntCircuitIngredient.isIntegratedCircuit(stack)) {
                            return OptionalInt.of(IntCircuitIngredient.getCircuitConfiguration(stack));
                        }
                    }
                    return OptionalInt.of(0);
                }
            }
        }
        return OptionalInt.empty();
    }

    /**
     * Resolves an {@link IGhostSlotConfigurable} target from either a direct object or a GregTech
     * {@link MetaTileEntityHolder} tile entity.
     */
    @Nullable
    public static IGhostSlotConfigurable findGhostCircuitTarget(@Nullable final TileEntity tile,
                                                                @Nullable final Object direct) {
        if (direct instanceof IGhostSlotConfigurable configurable && configurable.hasGhostCircuitInventory()) {
            return configurable;
        }
        if (tile instanceof IGregTechTileEntity gtTile && tile instanceof MetaTileEntityHolder) {
            final MetaTileEntity mte = gtTile.getMetaTileEntity();
            if (mte instanceof IGhostSlotConfigurable configurable && configurable.hasGhostCircuitInventory()) {
                return configurable;
            }
        }
        if (tile instanceof IGhostSlotConfigurable configurable && configurable.hasGhostCircuitInventory()) {
            return configurable;
        }
        return null;
    }

    /**
     * Reads the current ghost circuit value ({@code -1} for {@link GhostCircuitItemStackHandler#NO_CONFIG}
     * or {@code 0..32}) from an {@link IGhostSlotConfigurable} target so it can be restored if a push fails.
     */
    public static OptionalInt readGhostCircuitConfig(@Nullable final IGhostSlotConfigurable target) {
        if (target == null) {
            return OptionalInt.empty();
        }
        if (target instanceof ReadableGhostCircuitTarget readable) {
            return OptionalInt.of(readable.appcompat$getGhostCircuitConfig());
        }
        final GhostCircuitItemStackHandler handler = findGhostHandler(target);
        if (handler != null) {
            return OptionalInt.of(handler.getCircuitValue());
        }
        return OptionalInt.empty();
    }

    /**
     * Restores a previously backed-up ghost circuit configuration (including {@code -1} = NO_CONFIG).
     */
    public static void restoreGhostCircuitConfig(@Nullable final IGhostSlotConfigurable target,
                                                 @Nullable final OptionalInt previous) {
        if (target == null || previous == null || previous.isEmpty()) {
            return;
        }
        target.setGhostCircuitConfig(previous.getAsInt());
    }

    /**
     * Backs up the target's existing ghost circuit and applies {@code targetCircuit}.
     */
    public static OptionalInt backupAndApplyGhostCircuit(final IGhostSlotConfigurable target,
                                                         final int targetCircuit) {
        final OptionalInt previous = readGhostCircuitConfig(target);
        target.setGhostCircuitConfig(targetCircuit);
        return previous;
    }

    /**
     * Invokes {@link ICraftingMachine#pushPattern} after the circuit has been applied, rolling back
     * {@code previous} if the push returns {@code false} or throws.
     */
    public static boolean invokePushPatternWithRollback(final ICraftingMachine machine,
                                                        final IGhostSlotConfigurable ghostTarget,
                                                        @Nullable final OptionalInt previous,
                                                        final IPatternDetails pattern,
                                                        final KeyCounter[] inputs,
                                                        final int multiplier,
                                                        final EnumFacing direction) {
        boolean accepted = false;
        try {
            accepted = machine.pushPattern(pattern, inputs, multiplier, direction);
            return accepted;
        } finally {
            if (!accepted) {
                restoreGhostCircuitConfig(ghostTarget, previous);
            }
        }
    }

    /**
     * Atomic "configure circuit before first MODULATE insert, rollback on 0 / exception" helper
     * shared by {@code MixinCircuitConfiguredExternalTarget} and {@link ResettingExternalTarget}.
     */
    public static long insertExternalWithRollback(final Object wrapperInstance,
                                                  final PatternProviderTarget delegate,
                                                  final IGhostSlotConfigurable ghostTarget,
                                                  final int targetCircuit,
                                                  final AEKey what,
                                                  final long amount,
                                                  final Actionable mode,
                                                  final PatternProviderInsertionMode insertionMode) {
        if (mode != Actionable.MODULATE) {
            return delegate.insert(what, amount, mode, insertionMode);
        }
        final CircuitCardExecutionContext.Frame frame = CircuitCardExecutionContext.currentFrame();
        if (frame != null && frame.isExternalTargetApplied(wrapperInstance)) {
            return delegate.insert(what, amount, mode, insertionMode);
        }

        final OptionalInt previous = backupAndApplyGhostCircuit(ghostTarget, targetCircuit);
        long inserted = 0L;
        boolean completed = false;
        try {
            inserted = delegate.insert(what, amount, mode, insertionMode);
            completed = true;
            if (inserted > 0L) {
                if (frame != null) {
                    frame.markExternalTargetApplied(wrapperInstance);
                }
            } else {
                restoreGhostCircuitConfig(ghostTarget, previous);
            }
            return inserted;
        } finally {
            if (!completed) {
                restoreGhostCircuitConfig(ghostTarget, previous);
            }
        }
    }

    /**
     * Wraps a pattern containing a GregTech integrated circuit using {@code ae2gtaddon}'s
     * {@code GregTechCircuitPatternDetails.filterIntegratedCircuits}, stripping the circuit from
     * crafting plans while preserving its configuration for push time.
     */
    public static IPatternDetails filterIntegratedCircuits(final IPatternDetails patternDetails) {
        if (patternDetails == null || isFilteredCircuitPattern(patternDetails)) {
            return patternDetails;
        }
        final java.util.function.UnaryOperator<IPatternDetails> override = filterOverride;
        if (override != null) {
            return override.apply(patternDetails);
        }
        if (findPatternCircuitConfiguration(patternDetails).isEmpty()) {
            return patternDetails;
        }
        ensureAe2GtAddonPatternMethods();
        final MethodHandle h = ae2gtaddonFilterHandle;
        if (h == null) {
            return patternDetails;
        }
        try {
            final Object res = h.invoke(patternDetails);
            return res instanceof IPatternDetails wrapped ? wrapped : patternDetails;
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed invoking GregTechCircuitPatternDetails.filterIntegratedCircuits", t);
            return patternDetails;
        }
    }

    /**
     * Returns whether {@code patternDetails} is wrapped in {@code GregTechCircuitPatternDetails}.
     */
    public static boolean isFilteredCircuitPattern(@Nullable final IPatternDetails patternDetails) {
        if (patternDetails == null) {
            return false;
        }
        final Predicate<IPatternDetails> override = isFilteredOverride;
        if (override != null) {
            return override.test(patternDetails);
        }
        if (AE2GTADDON_CIRCUIT_PATTERN_CLASS.equals(patternDetails.getClass().getName())) {
            return true;
        }
        ensureAe2GtAddonPatternMethods();
        final MethodHandle h = ae2gtaddonIsFilteredHandle;
        if (h == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(h.invoke(patternDetails));
        } catch (final Throwable ignored) {
            return false;
        }
    }

    /**
     * Unwraps a {@code GregTechCircuitPatternDetails} wrapper back to its underlying pattern.
     */
    public static IPatternDetails unwrapCircuitPattern(final IPatternDetails patternDetails) {
        if (patternDetails == null || !isFilteredCircuitPattern(patternDetails)) {
            return patternDetails;
        }
        final java.util.function.UnaryOperator<IPatternDetails> override = unwrapOverride;
        if (override != null) {
            return override.apply(patternDetails);
        }
        ensureAe2GtAddonPatternMethods();
        final MethodHandle h = ae2gtaddonUnwrapHandle;
        if (h == null) {
            return patternDetails;
        }
        try {
            final Object res = h.invoke(patternDetails);
            return res instanceof IPatternDetails unwrapped ? unwrapped : patternDetails;
        } catch (final Throwable ignored) {
            return patternDetails;
        }
    }

    /**
     * Unwraps any {@link ae2.helpers.patternprovider.PseudoPatternDetails} layer nested inside a
     * {@code GregTechCircuitPatternDetails} wrapper while <em>preserving</em> the circuit filter
     * wrapper itself.
     * <p>
     * Stripping {@code GregTechCircuitPatternDetails} inside {@code PseudoPatternDetails.unwrap}
     * causes {@code PatternProviderLogic} to pair the raw (unfiltered, length-N) pattern with a
     * filtered (length-M &lt; N) {@code KeyCounter[]} {@code inputHolder} from
     * {@code CraftingCpuLogic}, crashing {@code AEProcessingPattern.getInputPushMultiplier} with
     * {@link ArrayIndexOutOfBoundsException}.
     */
    public static IPatternDetails unwrapPseudoPreservingCircuitFilter(final IPatternDetails details) {
        if (details == null || !isFilteredCircuitPattern(details)) {
            return details;
        }
        final IPatternDetails inner = unwrapCircuitPattern(details);
        if (inner == details || !ae2.helpers.patternprovider.PseudoPatternDetails.isPseudo(inner)) {
            return details;
        }
        final IPatternDetails pseudoUnwrapped = ae2.helpers.patternprovider.PseudoPatternDetails.unwrap(inner);
        return filterIntegratedCircuits(pseudoUnwrapped);
    }

    /**
     * Matches {@code candidate} against {@code patterns}, unwrapping {@code GregTechCircuitPatternDetails}
     * and {@link ae2.helpers.patternprovider.PseudoPatternDetails} layers so filtered patterns exposed
     * by {@code getAvailablePatterns()} match the raw patterns stored in {@code PatternProviderLogic.patterns}.
     */
    public static boolean containsPattern(@Nullable final Iterable<? extends IPatternDetails> patterns,
                                          @Nullable final Object candidate) {
        if (patterns == null || candidate == null) {
            return false;
        }
        final Object unwrappedCandidate = candidate instanceof IPatternDetails pd
            ? unwrapAllLayers(pd)
            : candidate;
        for (final IPatternDetails existing : patterns) {
            if (existing == null) {
                continue;
            }
            if (existing.equals(candidate) || existing.equals(unwrappedCandidate)) {
                return true;
            }
            final IPatternDetails unwrappedExisting = unwrapAllLayers(existing);
            if (unwrappedExisting.equals(candidate) || unwrappedExisting.equals(unwrappedCandidate)) {
                return true;
            }
        }
        return false;
    }

    private static IPatternDetails unwrapAllLayers(final IPatternDetails details) {
        IPatternDetails current = details;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            IPatternDetails next = current;
            if (isFilteredCircuitPattern(next)) {
                next = unwrapCircuitPattern(next);
            }
            if (ae2.helpers.patternprovider.PseudoPatternDetails.isPseudo(next)) {
                next = ae2.helpers.patternprovider.PseudoPatternDetails.unwrap(next);
            }
            if (next == current) {
                break;
            }
            current = next;
        }
        return current;
    }

    /**
     * Mirrors {@code GregTechCircuitPatternDetails.setActiveCircuitConfiguration} /
     * {@code clearActiveCircuitConfiguration} for interop with {@code ae2gtaddon} helpers.
     */
    public static void syncAe2GtAddonActiveCircuit(final int circuitConfig) {
        ensureAe2GtAddonPatternMethods();
        try {
            if (circuitConfig >= 0) {
                final MethodHandle h = ae2gtaddonSetActiveHandle;
                if (h != null) {
                    h.invoke(circuitConfig);
                }
            } else {
                final MethodHandle h = ae2gtaddonClearActiveHandle;
                if (h != null) {
                    h.invoke();
                }
            }
        } catch (final Throwable ignored) {
            // Optional interop only.
        }
    }

    /**
     * Filters any pattern containing a GregTech integrated circuit out of a provider's advertised
     * pattern list when {@code ae2gtaddon:circuit_card} is installed.
     */
    @Nullable
    public static List<IPatternDetails> filterAvailablePatterns(@Nullable final IUpgradeInventory upgrades,
                                                                @Nullable final List<IPatternDetails> available) {
        if (available == null || available.isEmpty() || !hasCircuitCard(upgrades)) {
            return available;
        }
        List<IPatternDetails> copy = null;
        for (int i = 0; i < available.size(); i++) {
            final IPatternDetails original = available.get(i);
            final IPatternDetails filtered = filterIntegratedCircuits(original);
            if (filtered != original) {
                if (copy == null) {
                    copy = new java.util.ArrayList<>(available.size());
                    for (int j = 0; j < i; j++) {
                        copy.add(available.get(j));
                    }
                }
                copy.add(filtered);
            } else if (copy != null) {
                copy.add(original);
            }
        }
        return copy != null ? copy : available;
    }

    /**
     * Wraps an external target so that on real {@code MODULATE} push, the target's ghost circuit
     * is configured to {@code targetCircuit} ({@code 0..32} or {@link #NO_CIRCUIT_SENTINEL} {@code -1})
     * before the first real insertion, with full backup and rollback on {@code 0} / exception.
     */
    public static PatternProviderTarget wrapConfiguredExternalTarget(final PatternProviderTarget delegate,
                                                                     final IGhostSlotConfigurable ghostTarget,
                                                                     final int targetCircuit) {
        return new ConfiguredExternalTarget(delegate, ghostTarget, targetCircuit);
    }

    /**
     * Wraps a crafting machine so that on real {@code pushPattern}, the target's ghost circuit is
     * configured to {@code targetCircuit} ({@code 0..32} or {@link #NO_CIRCUIT_SENTINEL} {@code -1})
     * before delegation, with full backup and rollback on {@code false} / exception.
     */
    public static ICraftingMachine wrapConfiguredCraftingMachine(final ICraftingMachine delegate,
                                                                 final IGhostSlotConfigurable ghostTarget,
                                                                 final int targetCircuit) {
        return new ConfiguredCraftingMachine(delegate, ghostTarget, targetCircuit);
    }

    /**
     * Wraps an external target so that on real {@code MODULATE} push of a no-circuit pattern,
     * the target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) with rollback.
     */
    public static PatternProviderTarget wrapResetExternalTarget(final PatternProviderTarget delegate,
                                                                final IGhostSlotConfigurable ghostTarget) {
        return wrapConfiguredExternalTarget(delegate, ghostTarget, NO_CIRCUIT_SENTINEL);
    }

    /**
     * Wraps a crafting machine so that on real {@code pushPattern} of a no-circuit pattern,
     * the target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) with rollback.
     */
    public static ICraftingMachine wrapResetCraftingMachine(final ICraftingMachine delegate,
                                                            final IGhostSlotConfigurable ghostTarget) {
        return wrapConfiguredCraftingMachine(delegate, ghostTarget, NO_CIRCUIT_SENTINEL);
    }

    /**
     * Wraps direct {@code PatternProviderLogic.PushTargetSet} targets when pushing a pattern
     * <em>without</em> a programmed circuit from a provider equipped with {@code ae2gtaddon:circuit_card},
     * so the chosen target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) on real push.
     */
    public static void wrapNoCircuitResetPushTargetSet(@Nullable final Object targetSet,
                                                       @Nullable final TileEntity hostTile) {
        wrapConfiguredPushTargetSet(targetSet, hostTile, NO_CIRCUIT_SENTINEL);
    }

    /**
     * Wraps direct {@code PatternProviderLogic.PushTargetSet} targets so the chosen target's ghost
     * circuit is set to {@code targetCircuit} ({@code 0..32} or {@link #NO_CIRCUIT_SENTINEL} {@code -1})
     * on real push (never on probe), skipping targets already wrapped.
     */
    @SuppressWarnings("unchecked")
    public static void wrapConfiguredPushTargetSet(@Nullable final Object targetSet,
                                                   @Nullable final TileEntity hostTile,
                                                   final int targetCircuit) {
        if (targetSet == null || hostTile == null) {
            return;
        }
        final World world = hostTile.getWorld();
        if (world == null) {
            return;
        }
        if (!ensurePushTargetReflection(targetSet)) {
            return;
        }
        final BlockPos hostPos = hostTile.getPos();
        try {
            final Object machineListObj = pushTargetSetMachineTargetsMethod.invoke(targetSet);
            if (machineListObj instanceof List<?> rawMachines) {
                final List<Object> machines = (List<Object>) rawMachines;
                for (int i = 0; i < machines.size(); i++) {
                    final Object entry = machines.get(i);
                    if (entry == null) {
                        continue;
                    }
                    final ICraftingMachine machine = (ICraftingMachine) machinePushTargetMachineMethod.invoke(entry);
                    final Object batchTarget = machinePushTargetBatchMethod.invoke(entry);
                    final EnumFacing ejectionDir = (EnumFacing) machinePushTargetDirMethod.invoke(entry);
                    if (machine == null || ejectionDir == null || isAlreadyCircuitWrappedMachine(machine)) {
                        continue;
                    }
                    final BlockPos adjPos = hostPos.offset(ejectionDir.getOpposite());
                    final TileEntity adjTile = world.isBlockLoaded(adjPos) ? world.getTileEntity(adjPos) : null;
                    final IGhostSlotConfigurable ghost = findGhostCircuitTarget(adjTile, machine);
                    if (ghost != null) {
                        final ICraftingMachine wrapped = wrapConfiguredCraftingMachine(machine, ghost, targetCircuit);
                        machines.set(i, machinePushTargetCtor.newInstance(wrapped, batchTarget, ejectionDir));
                    }
                }
            }

            final Object externalListObj = pushTargetSetExternalTargetsMethod.invoke(targetSet);
            if (externalListObj instanceof List<?> rawExternals) {
                final List<Object> externals = (List<Object>) rawExternals;
                for (int i = 0; i < externals.size(); i++) {
                    final Object entry = externals.get(i);
                    if (entry == null) {
                        continue;
                    }
                    final EnumFacing direction = (EnumFacing) externalTargetDirMethod.invoke(entry);
                    final PatternProviderTarget target = (PatternProviderTarget) externalTargetTargetMethod.invoke(entry);
                    if (target == null || direction == null || isAlreadyCircuitWrappedExternal(target)) {
                        continue;
                    }
                    final BlockPos adjPos = hostPos.offset(direction);
                    final TileEntity adjTile = world.isBlockLoaded(adjPos) ? world.getTileEntity(adjPos) : null;
                    final IGhostSlotConfigurable ghost = findGhostCircuitTarget(adjTile, null);
                    if (ghost != null) {
                        externals.set(i, externalTargetCtor.newInstance(
                            direction, wrapConfiguredExternalTarget(target, ghost, targetCircuit)
                        ));
                    }
                }
            }
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed to wrap circuit-configured targets in PatternProviderLogic", t);
        }
    }

    public static boolean isAlreadyCircuitWrappedMachine(@Nullable final ICraftingMachine machine) {
        if (machine == null) {
            return false;
        }
        return machine instanceof ConfiguredCraftingMachine
            || machine.getClass().getName().endsWith("$CircuitConfiguredCraftingMachine");
    }

    public static boolean isAlreadyCircuitWrappedExternal(@Nullable final PatternProviderTarget target) {
        if (target == null) {
            return false;
        }
        return target instanceof ConfiguredExternalTarget
            || target.getClass().getName().endsWith("$CircuitConfiguredExternalTarget");
    }

    private static boolean ensurePushTargetReflection(final Object targetSet) {
        if (pushTargetReflectInit) {
            return pushTargetSetMachineTargetsMethod != null
                && pushTargetSetExternalTargetsMethod != null
                && machinePushTargetCtor != null
                && externalTargetCtor != null;
        }
        synchronized (CircuitCardRuntimeGuard.class) {
            if (pushTargetReflectInit) {
                return pushTargetSetMachineTargetsMethod != null
                    && pushTargetSetExternalTargetsMethod != null
                    && machinePushTargetCtor != null
                    && externalTargetCtor != null;
            }
            try {
                final Class<?> setCls = targetSet.getClass();
                final Method mMachines = setCls.getDeclaredMethod("machineTargets");
                mMachines.setAccessible(true);
                final Method mExternals = setCls.getDeclaredMethod("externalTargets");
                mExternals.setAccessible(true);

                final Class<?> entryCls = Class.forName(
                    "ae2.helpers.patternprovider.PatternProviderLogic$MachinePushTarget"
                );
                final Method mMachine = entryCls.getDeclaredMethod("machine");
                mMachine.setAccessible(true);
                final Method mBatch = entryCls.getDeclaredMethod("batchTarget");
                mBatch.setAccessible(true);
                final Method mDir = entryCls.getDeclaredMethod("ejectionDirection");
                mDir.setAccessible(true);
                final Constructor<?> ctor = entryCls.getDeclaredConstructor(
                    ICraftingMachine.class,
                    ae2.api.implementations.blockentities.IPatternProviderBatchTarget.class,
                    EnumFacing.class
                );
                ctor.setAccessible(true);

                final Class<?> extCls = Class.forName(
                    "ae2.helpers.patternprovider.PatternProviderMergeHelper$ExternalTarget"
                );
                final Method mExtDir = extCls.getDeclaredMethod("direction");
                mExtDir.setAccessible(true);
                final Method mExtTarget = extCls.getDeclaredMethod("target");
                mExtTarget.setAccessible(true);
                final Constructor<?> extCtor = extCls.getDeclaredConstructor(
                    EnumFacing.class,
                    PatternProviderTarget.class
                );
                extCtor.setAccessible(true);

                pushTargetSetMachineTargetsMethod = mMachines;
                pushTargetSetExternalTargetsMethod = mExternals;
                machinePushTargetMachineMethod = mMachine;
                machinePushTargetBatchMethod = mBatch;
                machinePushTargetDirMethod = mDir;
                machinePushTargetCtor = ctor;
                externalTargetDirMethod = mExtDir;
                externalTargetTargetMethod = mExtTarget;
                externalTargetCtor = extCtor;
            } catch (final Throwable t) {
                AppliedCompatibility.LOGGER.warn("Unable to resolve PatternProviderLogic.PushTargetSet reflection", t);
            } finally {
                pushTargetReflectInit = true;
            }
            return pushTargetSetMachineTargetsMethod != null
                && pushTargetSetExternalTargetsMethod != null
                && machinePushTargetCtor != null
                && externalTargetCtor != null;
        }
    }

    /**
     * Captured circuit-control metadata bound to a {@code PatternProviderLogic.PendingSend}
     * instance at {@code addToSendList} time so deferred {@code sendStacksOut()} retries enforce
     * strict "set ghost circuit before insert" ordering with rollback and cleanup.
     */
    public record PendingSendCircuitBinding(int desiredCircuitConfig,
                                            boolean fromP2p,
                                            @Nullable EnumFacing direction) {
    }

    /**
     * Binds {@code pendingSend} (keyed by weak object identity to avoid {@code record} value
     * equality collisions and prevent memory leaks) to {@code desiredCircuitConfig} ({@code 0..32}
     * or {@link #NO_CIRCUIT_SENTINEL} {@code -1}), P2P origin flag, and target direction.
     */
    public static void bindPendingSend(@Nullable final Object pendingSend,
                                       final int desiredCircuitConfig,
                                       final boolean fromP2p,
                                       @Nullable final EnumFacing direction) {
        expungeStalePendingSendBindings();
        if (pendingSend == null) {
            return;
        }
        PENDING_SEND_BINDINGS.put(
            new WeakIdentityKey(pendingSend, PENDING_SEND_REF_QUEUE),
            new PendingSendCircuitBinding(desiredCircuitConfig, fromP2p, direction)
        );
    }

    /**
     * Binds {@code pendingSend} to the active {@link CircuitCardExecutionContext} when circuit
     * control is active.
     */
    public static void bindPendingSendIfContextActive(@Nullable final Object pendingSend,
                                                      @Nullable final EnumFacing direction) {
        if (pendingSend == null || !CircuitCardExecutionContext.isCircuitControlActive()) {
            return;
        }
        bindPendingSend(
            pendingSend,
            CircuitCardExecutionContext.getDesiredCircuitConfig(),
            CircuitCardExecutionContext.isFromP2pActive(),
            direction
        );
    }

    /**
     * Looks up the circuit binding for a queued {@code PendingSend} instance by reference identity.
     */
    @Nullable
    public static PendingSendCircuitBinding getPendingSendBinding(@Nullable final Object pendingSend) {
        expungeStalePendingSendBindings();
        if (pendingSend == null) {
            return null;
        }
        return PENDING_SEND_BINDINGS.get(new WeakIdentityKey(pendingSend, null));
    }

    /**
     * Removes any circuit binding for a dequeued or cleared {@code PendingSend} instance.
     */
    public static void removePendingSendBinding(@Nullable final Object pendingSend) {
        expungeStalePendingSendBindings();
        if (pendingSend == null) {
            return;
        }
        PENDING_SEND_BINDINGS.remove(new WeakIdentityKey(pendingSend, null));
    }

    /**
     * Transfers the circuit binding from a partially sent {@code PendingSend} instance to the
     * replacement {@code PendingSend} instance stored back into {@code pendingSendList}.
     */
    public static void transferPendingSendBinding(@Nullable final Object previousPendingSend,
                                                  @Nullable final Object replacementPendingSend) {
        expungeStalePendingSendBindings();
        if (previousPendingSend == null) {
            return;
        }
        final PendingSendCircuitBinding binding = PENDING_SEND_BINDINGS.remove(
            new WeakIdentityKey(previousPendingSend, null)
        );
        if (binding != null && replacementPendingSend != null) {
            PENDING_SEND_BINDINGS.put(
                new WeakIdentityKey(replacementPendingSend, PENDING_SEND_REF_QUEUE),
                binding
            );
        }
    }

    /**
     * Eagerly removes bindings for every {@code PendingSend} in {@code pendingSends} (called before
     * {@code pendingSendList.clear()} in {@code clearContent()} / {@code readFromNBT()}).
     */
    public static void clearPendingSendBindings(@Nullable final Iterable<?> pendingSends) {
        expungeStalePendingSendBindings();
        if (pendingSends == null) {
            return;
        }
        for (final Object pendingSend : pendingSends) {
            if (pendingSend != null) {
                PENDING_SEND_BINDINGS.remove(new WeakIdentityKey(pendingSend, null));
            }
        }
    }

    /**
     * Guards a {@code PatternProviderLogic.sendStacksOut()} insertion with the bound circuit
     * configuration (if any): resolves any adjacent {@link IGhostSlotConfigurable} target on
     * {@code hostTile}'s bound direction, wraps {@code adapter} via
     * {@link #wrapConfiguredExternalTarget}, and activates a nested
     * {@link CircuitCardExecutionContext.Frame} so P2P {@code InputStorageApi} relays also enforce
     * strict set-circuit-before-insert with rollback on {@code 0} / exception.
     */
    public static long insertPendingSendWithCircuitGuard(@Nullable final Object pendingSend,
                                                         @Nullable final TileEntity hostTile,
                                                         final PatternProviderTarget adapter,
                                                         final AEKey what,
                                                         final long amount,
                                                         final Actionable mode,
                                                         final PatternProviderInsertionMode insertionMode) {
        final PendingSendCircuitBinding binding = getPendingSendBinding(pendingSend);
        if (binding == null) {
            return adapter.insert(what, amount, mode, insertionMode);
        }
        IGhostSlotConfigurable ghost = null;
        if (hostTile != null && binding.direction() != null) {
            final World world = hostTile.getWorld();
            if (world != null) {
                final BlockPos adjPos = hostTile.getPos().offset(binding.direction());
                final TileEntity adjTile = world.isBlockLoaded(adjPos) ? world.getTileEntity(adjPos) : null;
                ghost = findGhostCircuitTarget(adjTile, null);
            }
        }
        return insertBoundPendingSendWithCircuitGuard(binding, ghost, adapter, what, amount, mode, insertionMode);
    }

    /**
     * Core {@code sendStacksOut()} insertion guard accepting a pre-resolved
     * {@link IGhostSlotConfigurable} (also used by offline unit tests).
     */
    public static long insertBoundPendingSendWithCircuitGuard(@Nullable final PendingSendCircuitBinding binding,
                                                              @Nullable final IGhostSlotConfigurable ghostTarget,
                                                              final PatternProviderTarget adapter,
                                                              final AEKey what,
                                                              final long amount,
                                                              final Actionable mode,
                                                              final PatternProviderInsertionMode insertionMode) {
        if (binding == null) {
            return adapter.insert(what, amount, mode, insertionMode);
        }
        final int targetCircuit = binding.desiredCircuitConfig();
        final PatternProviderTarget guardedAdapter =
            ghostTarget != null && !isAlreadyCircuitWrappedExternal(adapter)
                ? wrapConfiguredExternalTarget(adapter, ghostTarget, targetCircuit)
                : adapter;
        final CircuitCardExecutionContext.Frame frame = CircuitCardExecutionContext.push(
            false, true, targetCircuit, binding.fromP2p()
        );
        syncAe2GtAddonActiveCircuit(targetCircuit);
        try {
            return guardedAdapter.insert(what, amount, mode, insertionMode);
        } finally {
            CircuitCardExecutionContext.pop(frame);
            final int restored = CircuitCardExecutionContext.isCircuitControlActive()
                ? CircuitCardExecutionContext.getDesiredCircuitConfig()
                : NO_CIRCUIT_SENTINEL;
            syncAe2GtAddonActiveCircuit(restored);
        }
    }

    public static int getPendingSendBindingCountForTesting() {
        expungeStalePendingSendBindings();
        return PENDING_SEND_BINDINGS.size();
    }

    public static void clearAllPendingSendBindingsForTesting() {
        PENDING_SEND_BINDINGS.clear();
        while (PENDING_SEND_REF_QUEUE.poll() != null) {
            // Drain queue.
        }
    }

    private static void expungeStalePendingSendBindings() {
        Reference<?> ref;
        while ((ref = PENDING_SEND_REF_QUEUE.poll()) != null) {
            PENDING_SEND_BINDINGS.remove(ref);
        }
    }

    private static final class WeakIdentityKey extends WeakReference<Object> {
        private final int identityHash;

        private WeakIdentityKey(final Object referent, @Nullable final ReferenceQueue<Object> queue) {
            super(referent, queue);
            this.identityHash = System.identityHashCode(referent);
        }

        @Override
        public int hashCode() {
            return this.identityHash;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof WeakIdentityKey other)) {
                return false;
            }
            final Object mine = this.get();
            final Object theirs = other.get();
            return mine != null && mine == theirs;
        }
    }

    public static void setTestOverrides(@Nullable final Item circuitCardItem,
                                        @Nullable final Predicate<AEKey> circuitMatcher) {
        cachedCircuitCardItem = circuitCardItem;
        circuitCardItemResolved = circuitCardItem != null;
        circuitKeyMatcherOverride = circuitMatcher;
    }

    public static void setCircuitPatternAdapterOverridesForTesting(
        @Nullable final Predicate<IPatternDetails> isFiltered,
        @Nullable final java.util.function.UnaryOperator<IPatternDetails> unwrap,
        @Nullable final java.util.function.UnaryOperator<IPatternDetails> filter) {
        isFilteredOverride = isFiltered;
        unwrapOverride = unwrap;
        filterOverride = filter;
    }

    /**
     * Optional seam for lightweight unit-test fakes implementing {@link IGhostSlotConfigurable}.
     */
    public interface ReadableGhostCircuitTarget extends IGhostSlotConfigurable {
        int appcompat$getGhostCircuitConfig();
    }

    private static final class ConfiguredExternalTarget implements PatternProviderTarget {
        private final PatternProviderTarget delegate;
        private final IGhostSlotConfigurable ghostTarget;
        private final int targetCircuit;
        private boolean appliedLocally;

        private ConfiguredExternalTarget(final PatternProviderTarget delegate,
                                         final IGhostSlotConfigurable ghostTarget,
                                         final int targetCircuit) {
            this.delegate = delegate;
            this.ghostTarget = ghostTarget;
            this.targetCircuit = targetCircuit;
        }

        @Override
        public long insert(final AEKey what, final long amount, final Actionable mode) {
            return insert(what, amount, mode, PatternProviderInsertionMode.DEFAULT);
        }

        @Override
        public long insert(final AEKey what, final long amount, final Actionable mode,
                           final PatternProviderInsertionMode insertionMode) {
            if (mode == Actionable.MODULATE && this.appliedLocally) {
                return this.delegate.insert(what, amount, mode, insertionMode);
            }
            final long inserted = insertExternalWithRollback(
                this, this.delegate, this.ghostTarget, this.targetCircuit, what, amount, mode, insertionMode
            );
            if (mode == Actionable.MODULATE && inserted > 0L) {
                this.appliedLocally = true;
            }
            return inserted;
        }

        @Override
        public boolean containsPatternInput(final Set<AEKey> patternInputs) {
            return this.delegate.containsPatternInput(patternInputs);
        }

        @Override
        public boolean containsAnyStack() {
            return this.delegate.containsAnyStack();
        }

        @Override
        public boolean hasEmptySlots() {
            return this.delegate.hasEmptySlots();
        }
    }

    private static final class ConfiguredCraftingMachine implements ICraftingMachine {
        private final ICraftingMachine delegate;
        private final IGhostSlotConfigurable ghostTarget;
        private final int targetCircuit;

        private ConfiguredCraftingMachine(final ICraftingMachine delegate,
                                          final IGhostSlotConfigurable ghostTarget,
                                          final int targetCircuit) {
            this.delegate = delegate;
            this.ghostTarget = ghostTarget;
            this.targetCircuit = targetCircuit;
        }

        @Override
        public PatternContainerGroup getCraftingMachineInfo() {
            return this.delegate.getCraftingMachineInfo();
        }

        @Override
        public boolean pushPattern(final IPatternDetails patternDetails, final KeyCounter[] inputs,
                                   final int multiplier, final EnumFacing ejectionDirection) {
            final OptionalInt previous = backupAndApplyGhostCircuit(this.ghostTarget, this.targetCircuit);
            return invokePushPatternWithRollback(
                this.delegate, this.ghostTarget, previous, patternDetails, inputs, multiplier, ejectionDirection
            );
        }

        @Override
        public boolean acceptsPlans() {
            return this.delegate.acceptsPlans();
        }
    }

    @Nullable
    private static GhostCircuitItemStackHandler findGhostHandler(final IGhostSlotConfigurable target) {
        final Class<?> clazz = target.getClass();
        Object cached = GHOST_HANDLER_FIELD_CACHE.get(clazz);
        if (cached == null) {
            cached = resolveGhostHandlerField(clazz);
            GHOST_HANDLER_FIELD_CACHE.put(clazz, cached);
        }
        if (cached == MISSING_FIELD_SENTINEL) {
            return null;
        }
        try {
            final Object value = ((Field) cached).get(target);
            return value instanceof GhostCircuitItemStackHandler handler ? handler : null;
        } catch (final Throwable t) {
            return null;
        }
    }

    private static Object resolveGhostHandlerField(final Class<?> clazz) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            final Field[] declared = current.getDeclaredFields();
            for (int i = 0; i < declared.length; i++) {
                final Field f = declared[i];
                if (GhostCircuitItemStackHandler.class.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        return f;
                    } catch (final Throwable ignored) {
                        return MISSING_FIELD_SENTINEL;
                    }
                }
            }
            current = current.getSuperclass();
        }
        return MISSING_FIELD_SENTINEL;
    }

    @Nullable
    private static Item resolveCircuitCardItem() {
        if (circuitCardItemResolved) {
            return cachedCircuitCardItem;
        }
        try {
            final Item found = ForgeRegistries.ITEMS.getValue(CIRCUIT_CARD_ID);
            if (found != null) {
                cachedCircuitCardItem = found;
                circuitCardItemResolved = true;
                return found;
            }
        } catch (final Throwable ignored) {
            // Outside Forge registry runtime.
        }
        return null;
    }

    public static void bindAe2GtAddonPatternHandlesForTesting(@Nullable final Class<?> targetClass) {
        synchronized (CircuitCardRuntimeGuard.class) {
            ae2gtaddonFindCircuitHandle = null;
            ae2gtaddonFilterHandle = null;
            ae2gtaddonIsFilteredHandle = null;
            ae2gtaddonUnwrapHandle = null;
            ae2gtaddonSetActiveHandle = null;
            ae2gtaddonClearActiveHandle = null;
            if (targetClass == null) {
                findCircuitReflectInit = false;
                return;
            }
            bindAe2GtAddonPatternHandles(targetClass);
            findCircuitReflectInit = true;
        }
    }

    public static boolean areAllAe2GtAddonPatternHandlesBoundForTesting() {
        return ae2gtaddonFindCircuitHandle != null
            && ae2gtaddonFilterHandle != null
            && ae2gtaddonIsFilteredHandle != null
            && ae2gtaddonUnwrapHandle != null
            && ae2gtaddonSetActiveHandle != null
            && ae2gtaddonClearActiveHandle != null;
    }

    private static void ensureAe2GtAddonPatternMethods() {
        if (findCircuitReflectInit) {
            return;
        }
        synchronized (CircuitCardRuntimeGuard.class) {
            if (findCircuitReflectInit) {
                return;
            }
            try {
                final Class<?> cls = Class.forName(
                    AE2GTADDON_CIRCUIT_PATTERN_CLASS,
                    false,
                    CircuitCardRuntimeGuard.class.getClassLoader()
                );
                bindAe2GtAddonPatternHandles(cls);
            } catch (final Throwable t) {
                AppliedCompatibility.LOGGER.warn("Unable to bind GregTechCircuitPatternDetails methods", t);
            } finally {
                findCircuitReflectInit = true;
            }
        }
    }

    /**
     * Binds {@code GregTechCircuitPatternDetails}'s static methods via
     * {@link MethodHandles.Lookup#findStatic} rather than {@link Class#getMethod}.
     * <p>
     * {@link Class#getMethod} calls HotSpot's native {@code Class.getDeclaredMethods0}, which
     * eagerly resolves the parameter/return types of every declared method on the class—including
     * {@code getTooltip(World, net.minecraft.client.util.ITooltipFlag)}—and fails with
     * {@link NoClassDefFoundError} on a dedicated server where {@code ITooltipFlag} does not exist.
     */
    private static void bindAe2GtAddonPatternHandles(final Class<?> cls) {
        final MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        ae2gtaddonFindCircuitHandle = findStaticHandle(
            lookup, cls, "findCircuitConfiguration", MethodType.methodType(OptionalInt.class, IPatternDetails.class)
        );
        ae2gtaddonFilterHandle = findStaticHandle(
            lookup, cls, "filterIntegratedCircuits", MethodType.methodType(IPatternDetails.class, IPatternDetails.class)
        );
        ae2gtaddonIsFilteredHandle = findStaticHandle(
            lookup, cls, "isFiltered", MethodType.methodType(boolean.class, IPatternDetails.class)
        );
        ae2gtaddonUnwrapHandle = findStaticHandle(
            lookup, cls, "unwrap", MethodType.methodType(IPatternDetails.class, IPatternDetails.class)
        );
        ae2gtaddonSetActiveHandle = findStaticHandle(
            lookup, cls, "setActiveCircuitConfiguration", MethodType.methodType(void.class, int.class)
        );
        ae2gtaddonClearActiveHandle = findStaticHandle(
            lookup, cls, "clearActiveCircuitConfiguration", MethodType.methodType(void.class)
        );
    }

    @Nullable
    private static MethodHandle findStaticHandle(final MethodHandles.Lookup lookup,
                                                 final Class<?> cls,
                                                 final String name,
                                                 final MethodType type) {
        try {
            return lookup.findStatic(cls, name, type);
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn(
                "Unable to bind {}.{}{}", cls.getName(), name, type.toMethodDescriptorString(), t
            );
            return null;
        }
    }

    @Nullable
    private static OptionalInt invokeAe2GtAddonFindCircuit(final IPatternDetails patternDetails) {
        ensureAe2GtAddonPatternMethods();
        final MethodHandle h = ae2gtaddonFindCircuitHandle;
        if (h == null) {
            return null;
        }
        try {
            final Object res = h.invoke(patternDetails);
            return res instanceof OptionalInt opt ? opt : null;
        } catch (final Throwable t) {
            return null;
        }
    }
}
