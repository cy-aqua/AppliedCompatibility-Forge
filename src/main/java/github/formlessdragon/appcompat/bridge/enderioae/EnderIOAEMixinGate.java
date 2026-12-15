package github.formlessdragon.appcompat.bridge.enderioae;

import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;

/**
 * Late-phase gate for the optional EnderIO Applied Energistics conduits mixins.
 * <p>
 * The early mixin config must not call Forge's mod table. Late configs are queued after the mod
 * list exists, so this gate can safely consult {@link Loader#isModLoaded(String)}.
 */
public final class EnderIOAEMixinGate {

    public static final String MOD_ID = "enderioconduitsappliedenergistics";

    private static volatile BooleanSupplier modLoadedSupplierOverride;

    private EnderIOAEMixinGate() {
    }

    public static void setModLoadedSupplierForTesting(final BooleanSupplier supplier) {
        modLoadedSupplierOverride = supplier;
    }

    public static boolean isEnderIOConduitModLoaded() {
        final BooleanSupplier override = modLoadedSupplierOverride;
        if (override != null) {
            return override.getAsBoolean();
        }
        try {
            return Loader.isModLoaded(MOD_ID);
        } catch (final Throwable early) {
            return false;
        }
    }

    public static boolean shouldApply(final boolean configEnabled) {
        return EnderIOCompatibilityPolicy.shouldApplyEnderIOAEMixin(configEnabled, isEnderIOConduitModLoaded());
    }
}
