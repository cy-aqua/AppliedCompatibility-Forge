package appeng.core.features.registries;

import appeng.api.movable.IMovableHandler;
import appeng.api.movable.IMovableRegistry;
import net.minecraft.tileentity.TileEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Legacy movable-tile registry. GroovyScript's {@code MovableTileRegistryAccessor} mixin reads the
 * {@code test} list and the {@code valid} map by name, so both fields keep those exact names and
 * types.
 */
public class MovableTileRegistry implements IMovableRegistry {

    private final List<Class<? extends TileEntity>> test = new ArrayList<>();
    private final HashMap<Class<? extends TileEntity>, IMovableHandler> valid = new HashMap<>();

    public boolean canMove(final Class<? extends TileEntity> tileClass) {
        if (tileClass == null) {
            return false;
        }
        if (test.contains(tileClass)) {
            return true;
        }
        for (final Class<? extends TileEntity> registered : valid.keySet()) {
            if (registered.isAssignableFrom(tileClass)) {
                return true;
            }
        }
        return false;
    }

    public void register(final Class<? extends TileEntity> tileClass, final IMovableHandler handler) {
        if (tileClass == null || handler == null) {
            return;
        }
        valid.put(tileClass, handler);
    }

    public void addToBlacklist(final Class<? extends TileEntity> tileClass) {
        if (tileClass != null) {
            test.add(tileClass);
        }
    }
}