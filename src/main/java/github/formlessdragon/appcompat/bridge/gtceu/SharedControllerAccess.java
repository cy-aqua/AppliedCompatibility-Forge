package github.formlessdragon.appcompat.bridge.gtceu;

/** Exposes the shared-controller tracking of a multiblock part to the mixins that need it. */
public interface SharedControllerAccess {

    SharedControllerTracker appcompat$trackers();

    /**
     * Drops the leaving controller and points the part at another one that is still attached.
     *
     * @return true when the part still has a controller, so the original detach must not run
     */
    boolean appcompat$detachKeepingOthers(Object leaving);
}