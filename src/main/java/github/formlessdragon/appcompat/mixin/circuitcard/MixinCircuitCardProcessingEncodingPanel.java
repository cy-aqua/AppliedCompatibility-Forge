package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.client.Point;
import ae2.client.gui.AEBaseGui;
import ae2.client.gui.WidgetContainer;
import ae2.client.gui.me.patternencode.ProcessingEncodingPanel;
import ae2.client.gui.widgets.ActionButton;
import ae2.client.gui.widgets.ToggleButton;
import ae2.integration.Integrations;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardUiHelper;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitEncodingPreferenceStore;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ensures the standard Pattern Encoding Terminal always displays the green/red circuit toggle
 * button ("写入编程电路" / "不写入编程电路") with persisted state:
 * <ul>
 *     <li>If {@code ae2gtaddon}'s {@code MixinProcessingEncodingPanel} ran, restyles and binds its
 *     existing button.</li>
 *     <li>If {@code ae2gtaddon.mixins.json} did not load (Forge 1.12.2 + MixinBooter), mounts an
 *     identical toggle button directly below {@code clearBtn} via {@link WidgetContainer#add(String, net.minecraft.client.gui.GuiButton, Point)}.</li>
 * </ul>
 */
@Mixin(value = ProcessingEncodingPanel.class, priority = 1100, remap = false)
public abstract class MixinCircuitCardProcessingEncodingPanel {

    private static final int BUTTON_VERTICAL_SPACING = 10;

    @Shadow(remap = false)
    private ActionButton clearBtn;

    @Unique
    @Nullable
    private ToggleButton appcompat$fallbackCircuitButton;

    @Inject(
        method = "<init>(Lae2/client/gui/AEBaseGui;Lae2/client/gui/WidgetContainer;)V",
        at = @At("TAIL"),
        require = 1,
        remap = false
    )
    private void appcompat$applyGreenRedCircuitToggle(final AEBaseGui<?> screen, final WidgetContainer widgets,
                                                      final CallbackInfo ci) {
        if (!CircuitCardUiHelper.initNormalProcessingPanel(this) && Integrations.hei().isEnabled()) {
            this.appcompat$fallbackCircuitButton = CircuitCardUiHelper.createFallbackCircuitToggleButton();
            widgets.add("appcompatProcessingCircuitToggle", this.appcompat$fallbackCircuitButton, Point.ZERO);
        }
    }

    @Inject(method = "updateBeforeRender()V", at = @At("TAIL"), require = 1, remap = false)
    private void appcompat$positionFallbackCircuitToggle(final CallbackInfo ci) {
        if (this.appcompat$fallbackCircuitButton != null && this.clearBtn != null) {
            this.appcompat$fallbackCircuitButton.setState(CircuitEncodingPreferenceStore.isIgnoreCircuit());
            this.appcompat$fallbackCircuitButton.x = this.clearBtn.x;
            this.appcompat$fallbackCircuitButton.y = this.clearBtn.y + BUTTON_VERTICAL_SPACING;
        }
    }

    @Inject(method = "setVisible(Z)V", at = @At("TAIL"), require = 1, remap = false)
    private void appcompat$toggleFallbackCircuitVisibility(final boolean visible, final CallbackInfo ci) {
        if (this.appcompat$fallbackCircuitButton != null) {
            this.appcompat$fallbackCircuitButton.setVisibility(visible);
        }
    }
}
