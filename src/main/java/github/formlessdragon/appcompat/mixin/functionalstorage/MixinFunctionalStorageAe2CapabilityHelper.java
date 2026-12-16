package github.formlessdragon.appcompat.mixin.functionalstorage;

import github.formlessdragon.appcompat.bridge.modcompat.FunctionalStorageCompatGuard;
import net.minecraftforge.common.capabilities.Capability;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Guards FunctionalStorageLegacy's {@code AE2CapabilityHelper.isStorageAccessor(Capability)} so a
 * {@code null} queried capability or {@code null} {@code Capabilities.STORAGE_MONITORABLE_ACCESSOR}
 * can never match via {@code null == null}.
 */
@Pseudo
@Mixin(targets = "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2CapabilityHelper", remap = false)
public abstract class MixinFunctionalStorageAe2CapabilityHelper {

    @Inject(
        method = "isStorageAccessor(Lnet/minecraftforge/common/capabilities/Capability;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$rejectNullStorageAccessorCapability(final Capability<?> capability,
                                                                      final CallbackInfoReturnable<Boolean> cir) {
        if (FunctionalStorageCompatGuard.shouldRejectStorageAccessorCapability(capability)) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
