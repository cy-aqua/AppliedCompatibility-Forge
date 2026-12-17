package github.formlessdragon.appcompat.bridge.gtcircuit;

import net.minecraftforge.fml.common.Loader;

import javax.annotation.Nullable;
import java.util.function.Predicate;

/**
 * Late-phase mod gate for the GregTech #2901 {@code IntCircuitBehaviour} dedicated-server sync
 * fix (item:148).
 * <p>
 * Gated strictly on {@code gregtech} and keeps zero hard references to GregTech, ModularUI, or any
 * client-only class so dedicated servers and installations without GregTech can discover and gate
 * the late mixin config safely without {@code NoClassDefFoundError}.
 */
public final class GtIntCircuitMixinGate {

    public static final String GREGTECH_MOD_ID = "gregtech";
    public static final String GT_CIRCUIT_MIXIN_CONFIG = "appcompat.gtcircuit.mixin.json";
    public static final String GT_CIRCUIT_MIXIN_PACKAGE = "github.formlessdragon.appcompat.mixin.gtcircuit.";

    private static volatile Predicate<String> modLoadedPredicateOverride;

    private GtIntCircuitMixinGate() {
    }

    public static void setModLoadedPredicateForTesting(@Nullable final Predicate<String> predicate) {
        modLoadedPredicateOverride = predicate;
    }

    public static boolean isModLoaded(@Nullable final String modId) {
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

    public static boolean shouldQueueConfig() {
        return isModLoaded(GREGTECH_MOD_ID);
    }

    public static boolean shouldQueueConfig(@Nullable final String mixinConfig) {
        return GT_CIRCUIT_MIXIN_CONFIG.equals(mixinConfig) && shouldQueueConfig();
    }

    public static boolean shouldApplyMixin(
        @Nullable final String targetClassName,
        @Nullable final String mixinClassName
    ) {
        return mixinClassName != null
            && mixinClassName.startsWith(GT_CIRCUIT_MIXIN_PACKAGE)
            && shouldQueueConfig();
    }
}
