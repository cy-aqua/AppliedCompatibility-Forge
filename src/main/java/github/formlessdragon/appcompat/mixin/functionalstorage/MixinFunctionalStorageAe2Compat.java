package github.formlessdragon.appcompat.mixin.functionalstorage;

import github.formlessdragon.appcompat.bridge.modcompat.FunctionalStorageCompatGuard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gates FunctionalStorageLegacy's classic AE2 compatibility bridge ({@code AE2Compat.isLoaded()})
 * to {@code false} under AE2 Supergiant where {@code Capabilities.STORAGE_MONITORABLE_ACCESSOR}
 * is intentionally unregistered ({@code null}).
 */
@Pseudo
@Mixin(targets = "com.xinyihl.functionalstoragelegacy.common.integration.ae2.AE2Compat", remap = false)
public abstract class MixinFunctionalStorageAe2Compat {

    @Inject(
        method = "isLoaded()Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$disableLegacyAe2CompatUnderAe2s(final CallbackInfoReturnable<Boolean> cir) {
        if (FunctionalStorageCompatGuard.shouldDisableLegacyAe2Compat()) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
