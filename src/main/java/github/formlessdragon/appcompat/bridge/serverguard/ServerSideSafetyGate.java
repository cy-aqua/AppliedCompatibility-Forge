package github.formlessdragon.appcompat.bridge.serverguard;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.relauncher.FMLLaunchHandler;
import net.minecraftforge.fml.relauncher.Side;

import javax.annotation.Nullable;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Dual-side mod and environment gate for dedicated-server safety guards (item:152).
 * <p>
 * Keeps zero hard references to optional mods or client-only classes so dedicated servers and
 * minimal installations can evaluate early and late guards safely without
 * {@code NoClassDefFoundError}.
 */
public final class ServerSideSafetyGate {

    public static final String SERVER_GUARD_MIXIN_CONFIG = "appcompat.serverguard.mixin.json";
    public static final String SERVER_GUARD_MIXIN_PACKAGE = "github.formlessdragon.appcompat.mixin.serverguard.";

    public static final String EARLY_ENTITY_VELOCITY_MIXIN = "mc.MixinEntityVelocityGuard";
    public static final String EARLY_COMMAND_TIME_MIXIN = "mc.MixinCommandTimeGuard";

    public static final String SUPERMARTIJN_ENTITY_MIXIN_RESOURCE =
        "com/supermartijn642/core/mixin/EntityMixin.class";
    public static final String UT_TIME_COMMAND_MIXIN_RESOURCE =
        "mod/acgaming/universaltweaks/tweaks/misc/commands/time/mixin/UTTimeCommandMixin.class";

    public static final String UNIVERSAL_TWEAKS_MOD_ID = "universaltweaks";
    public static final String JUST_ENOUGH_DIMENSIONS_MOD_ID = "justenoughdimensions";

    private static volatile BooleanSupplier physicalClientOverride;
    private static volatile BooleanSupplier effectiveClientOverride;
    private static volatile Predicate<String> resourcePresentOverride;
    private static volatile Predicate<String> modLoadedOverride;

    private ServerSideSafetyGate() {
    }

    public static void setPhysicalClientOverrideForTesting(@Nullable final BooleanSupplier supplier) {
        physicalClientOverride = supplier;
    }

    public static void setEffectiveClientOverrideForTesting(@Nullable final BooleanSupplier supplier) {
        effectiveClientOverride = supplier;
    }

    public static void setResourcePresentOverrideForTesting(@Nullable final Predicate<String> predicate) {
        resourcePresentOverride = predicate;
    }

    public static void setModLoadedOverrideForTesting(@Nullable final Predicate<String> predicate) {
        modLoadedOverride = predicate;
    }

    public static void resetTestingOverrides() {
        physicalClientOverride = null;
        effectiveClientOverride = null;
        resourcePresentOverride = null;
        modLoadedOverride = null;
    }

    public static boolean isPhysicalClient() {
        final BooleanSupplier override = physicalClientOverride;
        if (override != null) {
            try {
                return override.getAsBoolean();
            } catch (final Throwable ignored) {
                return false;
            }
        }
        return resolvePhysicalClientSide(
            () -> FMLCommonHandler.instance().getSide(),
            FMLLaunchHandler::side
        );
    }

    static boolean resolvePhysicalClientSide(final Supplier<Side> fmlSideSupplier,
                                             final Supplier<Side> launchHandlerSideSupplier) {
        try {
            final Side side = fmlSideSupplier.get();
            if (side != null) {
                return side.isClient();
            }
        } catch (final Throwable ignored) {
            // FMLCommonHandler.sidedDelegate may not be initialized yet during early bootstrap.
        }
        try {
            final Side launchSide = launchHandlerSideSupplier.get();
            return launchSide != null && launchSide.isClient();
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean isEffectiveClient() {
        final BooleanSupplier override = effectiveClientOverride;
        if (override != null) {
            try {
                return override.getAsBoolean();
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return FMLCommonHandler.instance().getEffectiveSide().isClient();
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean isResourcePresent(@Nullable final String resourcePath) {
        if (resourcePath == null || resourcePath.isEmpty()) {
            return false;
        }
        final Predicate<String> override = resourcePresentOverride;
        if (override != null) {
            try {
                return override.test(resourcePath);
            } catch (final Throwable ignored) {
                return false;
            }
        }
        final ClassLoader ownLoader = ServerSideSafetyGate.class.getClassLoader();
        if (ownLoader != null && ownLoader.getResource(resourcePath) != null) {
            return true;
        }
        final ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        return contextLoader != null && contextLoader != ownLoader && contextLoader.getResource(resourcePath) != null;
    }

    public static boolean isModLoaded(@Nullable final String modId) {
        if (modId == null || modId.isEmpty()) {
            return false;
        }
        final Predicate<String> override = modLoadedOverride;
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

    public static boolean shouldApplyEntityVelocityGuard() {
        return isResourcePresent(SUPERMARTIJN_ENTITY_MIXIN_RESOURCE);
    }

    public static boolean shouldApplyCommandTimeGuard() {
        return isResourcePresent(UT_TIME_COMMAND_MIXIN_RESOURCE);
    }

    public static boolean shouldQueueLateServerGuardConfig() {
        return isModLoaded(UNIVERSAL_TWEAKS_MOD_ID) && isModLoaded(JUST_ENOUGH_DIMENSIONS_MOD_ID);
    }

    public static boolean shouldQueueLateServerGuardConfig(@Nullable final String mixinConfig) {
        return SERVER_GUARD_MIXIN_CONFIG.equals(mixinConfig) && shouldQueueLateServerGuardConfig();
    }

    public static boolean shouldApplyLateServerGuardMixin(@Nullable final String targetClassName,
                                                          @Nullable final String mixinClassName) {
        return mixinClassName != null
            && mixinClassName.startsWith(SERVER_GUARD_MIXIN_PACKAGE)
            && shouldQueueLateServerGuardConfig();
    }
}
