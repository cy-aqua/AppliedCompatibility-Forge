package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.client.gui.AEBaseGui;
import ae2.client.gui.WidgetContainer;
import ae2.client.gui.me.patternencode.ProcessingEncodingPanel;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardUiHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs after {@code ae2gtaddon}'s {@code MixinProcessingEncodingPanel} (priority 1100) to restyle
 * the circuit toggle button with Supergiant's green/red icons, localized tooltips, default green
 * ("写入编程电路"), and persisted client-side toggle memory.
 */
@Mixin(value = ProcessingEncodingPanel.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardProcessingEncodingPanel {

    @Inject(
        method = "<init>(Lae2/client/gui/AEBaseGui;Lae2/client/gui/WidgetContainer;)V",
        at = @At("TAIL"),
        require = 1,
        remap = false
    )
    private void appcompat$applyGreenRedCircuitToggle(final AEBaseGui<?> screen, final WidgetContainer widgets,
                                                      final CallbackInfo ci) {
        CircuitCardUiHelper.initNormalProcessingPanel(this);
    }
}
