package github.formlessdragon.appcompat.bridge.circuitcard;

import ae2.api.client.PatternRecipeTransferEvent;
import ae2.api.client.PatternRecipeTransferSlot;
import ae2.api.crafting.IPatternDetails;
import ae2.api.inventories.InternalInventory;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.GenericStack;
import ae2.api.stacks.KeyCounter;
import ae2.container.implementations.PatternModifierPanel;
import ae2.container.me.patternencode.ProviderSelectionSession;
import ae2.parts.encoding.EncodingMode;
import github.formlessdragon.appcompat.AppliedCompatibility;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/**
 * Non-invasive ABI compatibility bridge between unmodified {@code ae2gtaddon-1.1.0-java21.jar}
 * and {@code Supergiant-Forge} (where {@code DimensionalBlockPos} is a record with {@code pos()},
 * {@code ProviderSelectionSession.directoryRevision} has no public getter,
 * {@code PatternModifierPanel.consumeBlankPattern()} became {@code findBlankPatternSlot()}, and
 * {@code it.unimi.dsi.fastutil} is relocated to {@code ae2.shadow.fastutil}).
 */
public final class CircuitCardAbiBridge {

    private static volatile boolean directoryRevisionResolved;
    private static volatile Field directoryRevisionField;

    private static volatile boolean extendedContainerReflectResolved;
    private static volatile Field extendedModeField;
    private static volatile Field clientExtendedModeField;
    private static volatile Method updateSlotVisibilityMethod;
    private static volatile Method updateExtendedSlotsMethod;
    private static volatile Method updateClientCraftingRecipeMethod;

    private static volatile boolean circuitImportModeClassResolved;
    private static volatile Class<?> circuitImportModeClass;

    private CircuitCardAbiBridge() {
    }

    /**
     * Reads {@code ProviderSelectionSession.directoryRevision} without requiring a removed getter.
     */
    public static long getDirectoryRevision(@Nullable final ProviderSelectionSession session) {
        if (session == null) {
            return 0L;
        }
        if (!directoryRevisionResolved) {
            synchronized (CircuitCardAbiBridge.class) {
                if (!directoryRevisionResolved) {
                    try {
                        final Field f = ProviderSelectionSession.class.getDeclaredField("directoryRevision");
                        f.setAccessible(true);
                        directoryRevisionField = f;
                    } catch (final Throwable t) {
                        AppliedCompatibility.LOGGER.warn(
                            "Unable to resolve ProviderSelectionSession.directoryRevision field", t
                        );
                    } finally {
                        directoryRevisionResolved = true;
                    }
                }
            }
        }
        final Field f = directoryRevisionField;
        if (f == null) {
            return 0L;
        }
        try {
            return f.getLong(session);
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("Failed reading ProviderSelectionSession.directoryRevision", t);
            return 0L;
        }
    }

    /**
     * Consumes one blank pattern from {@link PatternModifierPanel} using Supergiant's
     * {@link PatternModifierPanel#findBlankPatternSlot()} API.
     */
    public static boolean consumeBlankPattern(@Nullable final PatternModifierPanel panel) {
        if (panel == null) {
            return false;
        }
        final InternalInventory slot = panel.findBlankPatternSlot();
        if (slot == null) {
            return false;
        }
        final ItemStack extracted = slot.extractItem(0, 1, false);
        return extracted != null && !extracted.isEmpty();
    }

    /**
     * Mirrors {@code ContainerExtendedEncodingTerm.onServerDataSync} against Supergiant's
     * relocated {@code ae2.shadow.fastutil.shorts.ShortSet}.
     */
    public static void syncExtendedEncodingContainerClientState(@Nullable final Object container,
                                                                @Nullable final ShortSet data) {
        if (container == null || data == null) {
            return;
        }
        ensureExtendedContainerReflection(container.getClass());
        try {
            if ((data.contains((short) 98) || data.contains((short) 99))
                && extendedModeField != null && clientExtendedModeField != null) {
                clientExtendedModeField.set(container, extendedModeField.get(container));
            }
            if (updateSlotVisibilityMethod != null) {
                updateSlotVisibilityMethod.invoke(container);
            }
            if (updateExtendedSlotsMethod != null) {
                updateExtendedSlotsMethod.invoke(container);
            }
            if ((data.contains((short) 78)
                || data.contains((short) 79)
                || data.contains((short) 80)
                || data.contains((short) 81)
                || data.contains((short) 97))
                && updateClientCraftingRecipeMethod != null) {
                updateClientCraftingRecipeMethod.invoke(container);
            }
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn(
                "Failed syncing ContainerExtendedEncodingTerm client state in onServerDataSync", t
            );
        }
    }

    /**
     * Safe replacement for {@code GregTechCircuitPatternDetails.filterInputHolder(KeyCounter[])}
     * using {@link KeyCounter#forEach(java.util.function.ObjLongConsumer)} so relocated
     * {@code ae2.shadow.fastutil.objects.Object2LongMap$Entry} never causes a
     * {@link ClassCastException}.
     */
    public static KeyCounter[] filterInputHolder(final KeyCounter[] inputHolder) {
        Objects.requireNonNull(inputHolder, "inputHolder");
        final KeyCounter[] filtered = new KeyCounter[inputHolder.length];
        for (int i = 0; i < inputHolder.length; i++) {
            filtered[i] = filterInputCounter(inputHolder[i]);
        }
        return filtered;
    }

    /**
     * Safe replacement for {@code GregTechCircuitPatternDetails.filterInputCounter(KeyCounter)}
     * without casting {@link KeyCounter#iterator()} entries to unrelocated fastutil types.
     */
    public static KeyCounter filterInputCounter(@Nullable final KeyCounter input) {
        final KeyCounter filtered = new KeyCounter();
        if (input == null) {
            return filtered;
        }
        input.forEach((final AEKey key, final long amount) -> {
            if (!CircuitCardRuntimeGuard.isIntegratedCircuitKey(key)) {
                filtered.add(key, amount);
            }
        });
        return filtered;
    }

    /**
     * Safe replacement for {@code GregTechCircuitPatternDetails.getInputPushMultiplier} without
     * casting {@link KeyCounter#iterator()} entries to unrelocated fastutil types.
     */
    public static long getInputPushMultiplier(final KeyCounter[] inputHolder,
                                              final IPatternDetails.IInput[] inputs) {
        long multiplier = Long.MAX_VALUE;
        for (int i = 0; i < inputs.length; i++) {
            final GenericStack[] possible = inputs[i].possibleInputs();
            if (possible.length == 0) {
                continue;
            }
            final long perCraft = Math.multiplyExact(possible[0].amount(), inputs[i].getMultiplier());
            if (perCraft <= 0L) {
                continue;
            }
            final long[] provided = new long[] { 0L };
            final KeyCounter bucket = i < inputHolder.length ? inputHolder[i] : null;
            if (bucket != null) {
                bucket.forEach((final AEKey key, final long amount) -> provided[0] += amount);
            }
            multiplier = Math.min(multiplier, provided[0] / perCraft);
        }
        return multiplier == Long.MAX_VALUE ? 1L : multiplier;
    }

    /**
     * Fallback HEI transfer circuit filter for standard {@code ContainerPatternEncodingTerm} when
     * {@code ae2gtaddon.mixins.json} was not loaded by Forge/MixinBooter (so the container does
     * not implement {@code ProcessingPatternCircuitImportMode}).
     */
    public static void filterStandardTerminalHeiTransferIfNeeded(@Nullable final PatternRecipeTransferEvent event) {
        if (event == null || event.getMode() != EncodingMode.PROCESSING) {
            return;
        }
        final Object container = event.getContainer();
        if (container != null && isInstanceOfCircuitImportMode(container)) {
            // ae2gtaddon's own mixin is active and already handled this event.
            return;
        }
        if (!CircuitEncodingPreferenceStore.isIgnoreCircuit()) {
            return;
        }
        final List<PatternRecipeTransferSlot> slots = event.getInputSlots();
        if (slots == null || slots.isEmpty()) {
            return;
        }
        for (int i = 0; i < slots.size(); i++) {
            dropCircuitFromTransferSlot(slots.get(i));
        }
    }

    public static void dropCircuitFromTransferSlot(@Nullable final PatternRecipeTransferSlot slot) {
        if (slot == null) {
            return;
        }
        final GenericStack stack = slot.getStack();
        if (stack != null && CircuitCardRuntimeGuard.isIntegratedCircuitKey(stack.what())) {
            slot.clear();
            return;
        }
        final List<AEKey> candidates = slot.getCandidates();
        if (candidates == null || candidates.isEmpty()) {
            return;
        }
        final Iterator<AEKey> it = candidates.iterator();
        while (it.hasNext()) {
            final AEKey candidate = it.next();
            if (candidate != null && CircuitCardRuntimeGuard.isIntegratedCircuitKey(candidate)) {
                it.remove();
            }
        }
    }

    private static boolean isInstanceOfCircuitImportMode(final Object container) {
        if (!circuitImportModeClassResolved) {
            synchronized (CircuitCardAbiBridge.class) {
                if (!circuitImportModeClassResolved) {
                    try {
                        circuitImportModeClass = Class.forName(
                            "com.formlessDragon.ae2gtaddon.integration.hei.ProcessingPatternCircuitImportMode"
                        );
                    } catch (final Throwable ignored) {
                        circuitImportModeClass = null;
                    } finally {
                        circuitImportModeClassResolved = true;
                    }
                }
            }
        }
        final Class<?> iface = circuitImportModeClass;
        return iface != null && iface.isInstance(container);
    }

    private static void ensureExtendedContainerReflection(final Class<?> containerClass) {
        if (extendedContainerReflectResolved) {
            return;
        }
        synchronized (CircuitCardAbiBridge.class) {
            if (extendedContainerReflectResolved) {
                return;
            }
            try {
                final Field fExt = containerClass.getDeclaredField("extendedMode");
                fExt.setAccessible(true);
                final Field fClientExt = containerClass.getDeclaredField("clientExtendedMode");
                fClientExt.setAccessible(true);
                final Method mVis = containerClass.getDeclaredMethod("updateSlotVisibility");
                mVis.setAccessible(true);
                final Method mSlots = containerClass.getDeclaredMethod("updateExtendedSlots");
                mSlots.setAccessible(true);
                final Method mRecipe = containerClass.getDeclaredMethod("updateClientCraftingRecipe");
                mRecipe.setAccessible(true);

                extendedModeField = fExt;
                clientExtendedModeField = fClientExt;
                updateSlotVisibilityMethod = mVis;
                updateExtendedSlotsMethod = mSlots;
                updateClientCraftingRecipeMethod = mRecipe;
            } catch (final Throwable t) {
                AppliedCompatibility.LOGGER.warn(
                    "Unable to resolve ContainerExtendedEncodingTerm reflection handles", t
                );
            } finally {
                extendedContainerReflectResolved = true;
            }
        }
    }
}
