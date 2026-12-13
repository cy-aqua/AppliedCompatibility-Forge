package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.client.gui.widgets.ToggleButton;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardUiHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Restyles {@code ae2gtaddon}'s {@code ExtendedProcessingEncodingPanel} circuit toggle button
 * identically to the standard pattern encoding terminal (green/red icons, localized tooltips,
 * default green "写入编程电路", shared persisted client preference).
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.client.gui.ExtendedProcessingEncodingPanel", remap = false)
public abstract class MixinCircuitCardExtendedProcessingEncodingPanel {

    @Shadow(remap = false)
    private ToggleButton ignoreCircuitButton;

    @Inject(method = "<init>", at = @At("TAIL"), require = 1, remap = false)
    private void appcompat$applyGreenRedExtendedCircuitToggle(final CallbackInfo ci) {
        CircuitCardUiHelper.initExtendedProcessingPanel(this, this.ignoreCircuitButton);
    }
}
