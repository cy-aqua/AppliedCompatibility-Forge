package github.formlessdragon.appcompat.bridge.ingameime;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;

/**
 * Late-phase gate for the optional IngameIME SDL3 HWND bridge.
 * <p>
 * The bridge may only be queued on the physical client and only when {@code ingameime} is loaded.
 * This class references no IngameIME, SDL, or lwjgl3ify type; it is safe to load on a dedicated
 * server and when those mods are absent.
 */
public final class IngameImeMixinGate {

    public static final String MOD_ID = "ingameime";

    private static volatile BooleanSupplier modLoadedSupplierOverride;
    private static volatile BooleanSupplier clientSideSupplierOverride;

    private IngameImeMixinGate() {
    }

    public static void setModLoadedSupplierForTesting(final BooleanSupplier supplier) {
        modLoadedSupplierOverride = supplier;
    }

    public static void setClientSideSupplierForTesting(final BooleanSupplier supplier) {
        clientSideSupplierOverride = supplier;
    }

    public static boolean isIngameImeLoaded() {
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
        return isClientSide() && isIngameImeLoaded();
    }

    public static boolean shouldApplyMixin() {
        return shouldQueue();
    }
}
