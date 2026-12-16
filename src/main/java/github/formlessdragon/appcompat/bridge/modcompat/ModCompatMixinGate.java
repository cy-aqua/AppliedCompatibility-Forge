package github.formlessdragon.appcompat.bridge.modcompat;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Late-phase mod and side gate for optional Stream 1 &amp; Stream 2 compatibility mixins
 * (item:145):
 * <ul>
 *     <li>{@code appcompat.functionalstorage.mixin.json}: gated on {@code functionalstoragelegacy}</li>
 *     <li>{@code appcompat.gtterminal.mixin.json}: gated on {@code gregtech}</li>
 *     <li>{@code appcompat.ae2additions.mixin.json}: gated on physical client + {@code ae2additions}</li>
 *     <li>{@code appcompat.gtliteae.mixin.json}: gated on {@code gtlitecore} + {@code ae2}</li>
 * </ul>
 * <p>
 * Keeps zero hard references to any optional mod or client-only class so dedicated servers and
 * minimal installations can discover late mixins safely without {@code NoClassDefFoundError}.
 */
public final class ModCompatMixinGate {

    public static final String FUNCTIONAL_STORAGE_MOD_ID = "functionalstoragelegacy";
    public static final String GREGTECH_MOD_ID = "gregtech";
    public static final String AE2_ADDITIONS_MOD_ID = "ae2additions";
    public static final String GTLITE_CORE_MOD_ID = "gtlitecore";
    public static final String AE2_MOD_ID = "ae2";

    public static final String FUNCTIONAL_STORAGE_MIXIN_CONFIG = "appcompat.functionalstorage.mixin.json";
    public static final String GT_TERMINAL_MIXIN_CONFIG = "appcompat.gtterminal.mixin.json";
    public static final String AE2_ADDITIONS_MIXIN_CONFIG = "appcompat.ae2additions.mixin.json";
    public static final String GTLITE_AE_MIXIN_CONFIG = "appcompat.gtliteae.mixin.json";

    private static volatile Predicate<String> modLoadedPredicateOverride;
    private static volatile BooleanSupplier clientSideSupplierOverride;

    private ModCompatMixinGate() {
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

    public static boolean shouldQueueFunctionalStorageConfig() {
        return isModLoaded(FUNCTIONAL_STORAGE_MOD_ID);
    }

    public static boolean shouldQueueGtTerminalConfig() {
        return isModLoaded(GREGTECH_MOD_ID);
    }

    public static boolean shouldQueueAe2AdditionsConfig() {
        return isClientSide() && isModLoaded(AE2_ADDITIONS_MOD_ID);
    }

    public static boolean shouldQueueGtLiteAeConfig() {
        return isModLoaded(GTLITE_CORE_MOD_ID) && isModLoaded(AE2_MOD_ID);
    }

    public static boolean shouldQueueConfig(final String mixinConfig) {
        if (FUNCTIONAL_STORAGE_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueFunctionalStorageConfig();
        }
        if (GT_TERMINAL_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueGtTerminalConfig();
        }
        if (AE2_ADDITIONS_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueAe2AdditionsConfig();
        }
        if (GTLITE_AE_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueGtLiteAeConfig();
        }
        return false;
    }

    public static boolean shouldApplyFunctionalStorageMixin(final String targetClassName,
                                                            final String mixinClassName) {
        return mixinClassName != null
            && mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.functionalstorage.")
            && shouldQueueFunctionalStorageConfig();
    }

    public static boolean shouldApplyGtTerminalMixin(final String targetClassName,
                                                     final String mixinClassName) {
        return mixinClassName != null
            && mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.gtterminal.")
            && shouldQueueGtTerminalConfig();
    }

    public static boolean shouldApplyAe2AdditionsMixin(final String targetClassName,
                                                       final String mixinClassName) {
        return mixinClassName != null
            && mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.ae2additions.")
            && shouldQueueAe2AdditionsConfig();
    }

    public static boolean shouldApplyGtLiteAeMixin(final String targetClassName,
                                                   final String mixinClassName) {
        return mixinClassName != null
            && mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.gtliteae.")
            && shouldQueueGtLiteAeConfig();
    }
}
