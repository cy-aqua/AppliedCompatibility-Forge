package github.formlessdragon.appcompat.bridge.gtcircuit;

/**
 * Bridge interface implemented by {@code MixinGhostCircuitSlotWidget} so client overlay helpers
 * can query and update a legacy MUI1 {@code GhostCircuitSlotWidget} without referencing any
 * {@code @Mixin} class in bytecode (item:149).
 */
public interface GtGhostCircuitSlotTarget {

    /**
     * @return the currently configured ghost circuit value ({@code 0..32}), or
     * {@link GtGhostCircuitPacketCodec#NO_CONFIG} ({@code -1}) when cleared/empty.
     */
    int appcompat$getGhostCircuitValue();

    /**
     * Updates the slot's local ghost circuit value, dispatches the corresponding GregTech
     * {@code writeClientAction} packet to the server, and refreshes its tooltip consumer.
     *
     * @return {@code true} if the value was valid and applied; {@code false} otherwise.
     */
    boolean appcompat$applyGhostCircuitSelection(int circuitValue);
}
