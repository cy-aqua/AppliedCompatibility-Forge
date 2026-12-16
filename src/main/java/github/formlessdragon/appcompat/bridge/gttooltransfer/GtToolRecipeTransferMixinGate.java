package github.formlessdragon.appcompat.bridge.gttooltransfer;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Late-phase gate for the optional GregTech multi-material tool recipe-transfer mixins (item:143).
 * <p>
 * Keeps zero hard references to AE2, JEI/HEI, GregTech, or client-only classes so that dedicated
 * servers and installations missing any of those mods can discover late mixins safely without
 * {@code NoClassDefFoundError}.
 */
public final class GtToolRecipeTransferMixinGate {

    public static final String AE2_MOD_ID = "ae2";
    public static final String JEI_MOD_ID = "jei";
    public static final String GREGTECH_MOD_ID = "gregtech";

    public static final String CLIENT_TARGET_CLASS = "ae2.integration.modules.hei.StandardRecipeTransferHandler";
    public static final String SERVER_TARGET_CLASS = "ae2.core.network.serverbound.RecipeTransferPacket";

    public static final String CLIENT_MIXIN_CLASS =
        "github.formlessdragon.appcompat.mixin.gttooltransfer.MixinStandardRecipeTransferHandler";
    public static final String SERVER_MIXIN_CLASS =
        "github.formlessdragon.appcompat.mixin.gttooltransfer.MixinRecipeTransferPacket";

    private static volatile Predicate<String> modLoadedPredicateOverride;
    private static volatile BooleanSupplier clientSideSupplierOverride;

    private GtToolRecipeTransferMixinGate() {
    }

    public static void setModLoadedPredicateForTesting(final Predicate<String> predicate) {
        modLoadedPredicateOverride = predicate;
    }

    public static void setClientSideSupplierForTesting(final BooleanSupplier supplier) {
        clientSideSupplierOverride = supplier;
    }

    public static boolean isModLoaded(final String modId) {
        if (modId == null || modId.isEmpty()) {
            return false;
        }
        final Predicate<String> override = modLoadedPredicateOverride;
        if (override != null) {
            try {
                return override.test(modId);
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return Loader.isModLoaded(modId);
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean isAe2Loaded() {
        return isModLoaded(AE2_MOD_ID);
    }

    public static boolean isJeiLoaded() {
        return isModLoaded(JEI_MOD_ID);
    }

    public static boolean isGregTechLoaded() {
        return isModLoaded(GREGTECH_MOD_ID);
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

    /**
     * Queues {@code appcompat.gttooltransfer.mixin.json} whenever AE2 and GregTech are present.
     * Per-mixin filtering in {@link #shouldApplyMixin(String, String)} ensures the client-only
     * HEI handler mixin is strictly gated on physical client + JEI/HEI presence.
     */
    public static boolean shouldQueueConfig() {
        return isAe2Loaded() && isGregTechLoaded();
    }

    public static boolean shouldApplyClientMixin() {
        return isClientSide() && isAe2Loaded() && isJeiLoaded() && isGregTechLoaded();
    }

    public static boolean shouldApplyServerMixin() {
        return isAe2Loaded() && isGregTechLoaded();
    }

    public static boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        if (CLIENT_MIXIN_CLASS.equals(mixinClassName)) {
            return shouldApplyClientMixin();
        }
        if (SERVER_MIXIN_CLASS.equals(mixinClassName)) {
            return shouldApplyServerMixin();
        }
        return false;
    }
}
