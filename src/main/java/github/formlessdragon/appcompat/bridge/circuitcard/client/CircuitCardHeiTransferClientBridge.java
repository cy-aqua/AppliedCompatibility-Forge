package github.formlessdragon.appcompat.bridge.circuitcard.client;

import ae2.api.client.PatternRecipeTransferEvent;
import ae2.api.client.PatternRecipeTransferSlot;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.GenericStack;
import ae2.parts.encoding.EncodingMode;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardRuntimeGuard;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitEncodingPreferenceStore;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.List;

/**
 * Strictly client-side bridge for filtering programmed integrated circuits out of HEI/JEI
 * {@link PatternRecipeTransferEvent} input slots on standard pattern encoding terminals.
 * <p>
 * Referenced ONLY by client-only mixin {@code MixinCircuitCardHeiPatternInputFilterHandler}
 * (listed under {@code "client"} in {@code appcompat.circuit-card.mixin.json}), keeping common
 * server-loaded {@code CircuitCardAbiBridge} free of {@code @SideOnly(Side.CLIENT)} descriptors.
 */
@SideOnly(Side.CLIENT)
public final class CircuitCardHeiTransferClientBridge {

    private CircuitCardHeiTransferClientBridge() {
    }

    /**
     * Enforces the persisted client circuit toggle during standard
     * {@code ContainerPatternEncodingTerm} / {@code ContainerPEATerm} HEI processing transfers.
     * <p>
     * Uses {@link CircuitEncodingPreferenceStore#isIgnoreCircuit()} directly so filtering works
     * identically when {@code ae2gtaddon.mixins.json} did not load, when it loaded completely
     * (idempotent with {@code ae2gtaddon}'s own filter because {@code CircuitCardUiHelper} keeps
     * the preference store synced on every click), and in any split-brain state where
     * {@code MixinContainerPatternEncodingTerm} applied without {@code MixinProcessingEncodingPanel}.
     */
    public static void filterStandardTerminalHeiTransferIfNeeded(@Nullable final PatternRecipeTransferEvent event) {
        if (event == null || event.getMode() != EncodingMode.PROCESSING) {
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
}
