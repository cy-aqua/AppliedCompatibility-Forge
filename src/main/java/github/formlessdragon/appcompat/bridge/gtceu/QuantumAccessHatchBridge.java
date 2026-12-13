package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.api.config.AccessRestriction;

/**
 * Duck interface mixed into GTLiteCore's {@code PartMachineQuantumAccessHatch} to expose priority,
 * access restriction, sticky mode, online/controller status, targeted storage refresh, and O(1)
 * incremental storage synchronization without runtime reflection.
 */
public interface QuantumAccessHatchBridge {

    int CONTROLLER_NONE = 0;
    int CONTROLLER_ITEM_ARRAY = 1;
    int CONTROLLER_FLUID_ARRAY = 2;

    int appcompat$getPriority();

    void appcompat$setPriority(int priority);

    AccessRestriction appcompat$getReadMode();

    void appcompat$setReadModeOrdinal(int ordinal);

    boolean appcompat$isSticky();

    void appcompat$setSticky(boolean sticky);

    boolean appcompat$isMeOnline();

    int appcompat$getControllerKind();

    boolean appcompat$isControllerWorkingEnabled();

    Object appcompat$getController();

    /**
     * Refreshes only this hatch's own node in Supergiant's {@code IStorageService}, avoiding a
     * full-grid node scan.
     *
     * @return {@code true} if handled via Supergiant's storage service
     */
    boolean appcompat$refreshOwnStorageProvider();

    void appcompat$bindFastAdapter(QuantumAccessStorageAdapter adapter);

    QuantumAccessStorageAdapter appcompat$getFastAdapter();

    boolean appcompat$isInAdapterMutation();

    void appcompat$setInAdapterMutation(boolean active);
}
