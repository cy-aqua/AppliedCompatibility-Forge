package github.formlessdragon.appcompat.bridge.gtceu;

import java.util.ArrayList;
import java.util.List;

/**
 * Remembers every multiblock controller a shared part is attached to.
 * <p>
 * GregTech's {@code MetaTileEntityMultiblockPart} keeps a single {@code controllerTile}, so when one
 * of two machines sharing a bus or hatch breaks, {@code removeFromMultiBlock} clears the field and the
 * remaining machine loses its part; the stocking parts additionally run {@code clearConfig()} when
 * {@code autoPull} is on, which wipes the configuration the surviving machine is still using. This
 * tracks the whole set instead, so the part only detaches when the last controller leaves and can be
 * pointed back at a controller that is still running.
 */
public final class SharedControllerTracker {

    private final List<Object> controllers = new ArrayList<>();

    public boolean attach(Object controller) {
        if (controller == null || this.controllers.contains(controller)) {
            return false;
        }
        this.controllers.add(controller);
        return true;
    }

    /**
     * Drops one controller.
     *
     * @return true when that controller was attached, so the caller may restore a remaining one
     */
    public boolean detach(Object controller) {
        return controller != null && this.controllers.remove(controller);
    }

    /** True when the controller that is leaving is the last one, so the original detach may run. */
    public boolean isOnlyRemaining(Object controller) {
        return this.controllers.size() <= 1 && (controller == null || this.controllers.contains(controller));
    }

    /** True when nothing is attached any more. */
    public boolean isEmpty() {
        return this.controllers.isEmpty();
    }

    /** Read-only view of the attached controllers, in attach order. */
    public java.util.List<Object> controllers() {
        return java.util.Collections.unmodifiableList(this.controllers);
    }
    public int size() {
        return this.controllers.size();
    }

    /**
     * The controller to fall back to once {@code leaving} is gone, or null when none is left.
     * <p>
     * The remaining controllers are preferred in attach order so the choice is stable between ticks.
     */
    public Object currentController(Object leaving) {
        for (Object controller : this.controllers) {
            if (controller != leaving) {
                return controller;
            }
        }
        return null;
    }
}
