package github.formlessdragon.appcompat.bridge.scalingguis;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;

/**
 * Late-phase gate for the optional client-only ScalingGUIs tooltip matrix-stack guard.
 * <p>
 * The mixin may only be queued on the physical client and only when {@code scalingguis} is loaded.
 * This class references no ScalingGUIs, Obscure Tooltips, or OpenGL type, so it is safe to load on
 * a dedicated server and in installations without ScalingGUIs.
 */
public final class ScalingGuisMixinGate {

    public static final String MOD_ID = "scalingguis";
    public static final String TARGET_CLASS = "spazley.scalingguis.handlers.ClientEventHandler";

    private static volatile BooleanSupplier modLoadedSupplierOverride;
    private static volatile BooleanSupplier clientSideSupplierOverride;

    private ScalingGuisMixinGate() {
    }

    public static void setModLoadedSupplierForTesting(final BooleanSupplier supplier) {
        modLoadedSupplierOverride = supplier;
    }

    public static void setClientSideSupplierForTesting(final BooleanSupplier supplier) {
        clientSideSupplierOverride = supplier;
    }

    public static boolean isScalingGuisLoaded() {
        final BooleanSupplier override = modLoadedSupplierOverride;
        if (override != null) {
            try {
                return override.getAsBoolean();
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return Loader.isModLoaded(MOD_ID);
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean isClientSide() {
        final BooleanSupplier override = clientSideSupplierOverride;
        if (override != null) {
            try {
                return override.getAsBoolean();
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return FMLCommonHandler.instance().getSide().isClient();
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean shouldQueue() {
        return isClientSide() && isScalingGuisLoaded();
    }

    public static boolean shouldApplyMixin() {
        return shouldQueue();
    }
}
