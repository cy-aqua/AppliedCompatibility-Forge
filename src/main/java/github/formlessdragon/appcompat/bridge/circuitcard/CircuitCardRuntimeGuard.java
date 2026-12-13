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

    private static final Object MISSING_FIELD_SENTINEL = new Object();
    private static final ConcurrentHashMap<Class<?>, Object> GHOST_HANDLER_FIELD_CACHE = new ConcurrentHashMap<>();

    private static volatile boolean circuitCardItemResolved;
    private static volatile Item cachedCircuitCardItem;
    private static volatile Predicate<AEKey> circuitKeyMatcherOverride;
    private static volatile boolean findCircuitReflectInit;
    private static volatile Method ae2gtaddonFindCircuitMethod;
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
        if (patternDetails.getClass().getName()
            .equals("com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails")) {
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
     * Wraps an external target so that on real {@code MODULATE} push of a no-circuit pattern,
     * the target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) with rollback.
     */
    public static PatternProviderTarget wrapResetExternalTarget(final PatternProviderTarget delegate,
                                                                final IGhostSlotConfigurable ghostTarget) {
        return new ResettingExternalTarget(delegate, ghostTarget);
    }

    /**
     * Wraps a crafting machine so that on real {@code pushPattern} of a no-circuit pattern,
     * the target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) with rollback.
     */
    public static ICraftingMachine wrapResetCraftingMachine(final ICraftingMachine delegate,
                                                            final IGhostSlotConfigurable ghostTarget) {
        return new ResettingCraftingMachine(delegate, ghostTarget);
    }

    /**
     * Wraps direct {@code PatternProviderLogic.PushTargetSet} targets when pushing a pattern
     * <em>without</em> a programmed circuit from a provider equipped with {@code ae2gtaddon:circuit_card},
     * so the chosen target's ghost circuit is reset to {@link #NO_CIRCUIT_SENTINEL} ({@code -1}) on real push.
     */
    @SuppressWarnings("unchecked")
    public static void wrapNoCircuitResetPushTargetSet(@Nullable final Object targetSet,
                                                       @Nullable final TileEntity hostTile) {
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
                    if (machine == null || ejectionDir == null || machine instanceof ResettingCraftingMachine) {
                        continue;
                    }
                    final BlockPos adjPos = hostPos.offset(ejectionDir.getOpposite());
                    final TileEntity adjTile = world.isBlockLoaded(adjPos) ? world.getTileEntity(adjPos) : null;
                    final IGhostSlotConfigurable ghost = findGhostCircuitTarget(adjTile, machine);
                    if (ghost != null) {
                        final ICraftingMachine wrapped = wrapResetCraftingMachine(machine, ghost);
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
                    if (target == null || direction == null || target instanceof ResettingExternalTarget) {
                        continue;
                    }
                    final BlockPos adjPos = hostPos.offset(direction);
                    final TileEntity adjTile = world.isBlockLoaded(adjPos) ? world.getTileEntity(adjPos) : null;
                    final IGhostSlotConfigurable ghost = findGhostCircuitTarget(adjTile, null);
                    if (ghost != null) {
                        externals.set(i, externalTargetCtor.newInstance(
                            direction, wrapResetExternalTarget(target, ghost)
                        ));
                    }
                }
            }
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed to wrap no-circuit reset targets in PatternProviderLogic", t);
        }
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

    public static void setTestOverrides(@Nullable final Item circuitCardItem,
                                        @Nullable final Predicate<AEKey> circuitMatcher) {
        cachedCircuitCardItem = circuitCardItem;
        circuitCardItemResolved = circuitCardItem != null;
        circuitKeyMatcherOverride = circuitMatcher;
    }

    /**
     * Optional seam for lightweight unit-test fakes implementing {@link IGhostSlotConfigurable}.
     */
    public interface ReadableGhostCircuitTarget extends IGhostSlotConfigurable {
        int appcompat$getGhostCircuitConfig();
    }

    private static final class ResettingExternalTarget implements PatternProviderTarget {
        private final PatternProviderTarget delegate;
        private final IGhostSlotConfigurable ghostTarget;
        private boolean appliedLocally;

        private ResettingExternalTarget(final PatternProviderTarget delegate,
                                        final IGhostSlotConfigurable ghostTarget) {
            this.delegate = delegate;
            this.ghostTarget = ghostTarget;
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
                this, this.delegate, this.ghostTarget, NO_CIRCUIT_SENTINEL, what, amount, mode, insertionMode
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

    private static final class ResettingCraftingMachine implements ICraftingMachine {
        private final ICraftingMachine delegate;
        private final IGhostSlotConfigurable ghostTarget;

        private ResettingCraftingMachine(final ICraftingMachine delegate,
                                         final IGhostSlotConfigurable ghostTarget) {
            this.delegate = delegate;
            this.ghostTarget = ghostTarget;
        }

        @Override
        public PatternContainerGroup getCraftingMachineInfo() {
            return this.delegate.getCraftingMachineInfo();
        }

        @Override
        public boolean pushPattern(final IPatternDetails patternDetails, final KeyCounter[] inputs,
                                   final int multiplier, final EnumFacing ejectionDirection) {
            final OptionalInt previous = backupAndApplyGhostCircuit(this.ghostTarget, NO_CIRCUIT_SENTINEL);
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

    @Nullable
    private static OptionalInt invokeAe2GtAddonFindCircuit(final IPatternDetails patternDetails) {
        if (!findCircuitReflectInit) {
            synchronized (CircuitCardRuntimeGuard.class) {
                if (!findCircuitReflectInit) {
                    try {
                        final Class<?> cls = Class.forName(
                            "com.formlessDragon.ae2gtaddon.integration.gregtech.GregTechCircuitPatternDetails"
                        );
                        ae2gtaddonFindCircuitMethod = cls.getMethod("findCircuitConfiguration", IPatternDetails.class);
                    } catch (final Throwable t) {
                        AppliedCompatibility.LOGGER.warn("Unable to bind GregTechCircuitPatternDetails.findCircuitConfiguration", t);
                    } finally {
                        findCircuitReflectInit = true;
                    }
                }
            }
        }
        final Method m = ae2gtaddonFindCircuitMethod;
        if (m == null) {
            return null;
        }
        try {
            final Object res = m.invoke(null, patternDetails);
            return res instanceof OptionalInt opt ? opt : null;
        } catch (final Throwable t) {
            return null;
        }
    }
}
