package github.formlessdragon.appcompat.bridge.gtcircuit;

import javax.annotation.Nullable;

/**
 * Bridge interface implemented by {@code MixinModularUIGui} so client ghost-circuit widgets can
 * attach a modal circuit selector overlay to the active {@code ModularUIGui} without closing the
 * server {@code ModularUIContainer} and without referencing any {@code @Mixin} class in bytecode
 * (item:149).
 */
public interface GtGhostCircuitOverlayHost {

    void appcompat$openGhostCircuitSelector(@Nullable GtGhostCircuitSlotTarget target);

    boolean appcompat$isGhostCircuitSelectorOpen();

    void appcompat$closeGhostCircuitSelector();
}
