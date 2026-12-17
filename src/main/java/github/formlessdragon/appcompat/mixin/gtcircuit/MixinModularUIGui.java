package github.formlessdragon.appcompat.mixin.gtcircuit;

import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitOverlayHost;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSlotTarget;
import github.formlessdragon.appcompat.bridge.gtcircuit.client.GtGhostCircuitSelectorClientBridge;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client-only modal circuit selector overlay host on GregTech #2901 legacy MUI1
 * {@code ModularUIGui} (item:149).
 * <p>
 * Keeps the underlying {@code ModularUIContainer} open on the server while rendering and routing
 * input to the 0..32 (+ clear) ghost circuit selector overlay above all widgets and inventory
 * slots. Registered strictly under {@code "client"} in {@code appcompat.gtcircuit.mixin.json} so
 * dedicated servers never load this class.
 */
@Pseudo
@Mixin(targets = "gregtech.api.gui.impl.ModularUIGui", remap = false)
public abstract class MixinModularUIGui extends GuiContainer implements GtGhostCircuitOverlayHost {

    @Unique
    private GtGhostCircuitSlotTarget appcompat$ghostCircuitSelectorTarget;

    private MixinModularUIGui() {
        super(null);
    }

    @Shadow
    public abstract void setHoveredSlot(Slot slot);

    @Override
    public void appcompat$openGhostCircuitSelector(final GtGhostCircuitSlotTarget target) {
        this.appcompat$ghostCircuitSelectorTarget = target;
    }

    @Override
    public boolean appcompat$isGhostCircuitSelectorOpen() {
        return this.appcompat$ghostCircuitSelectorTarget != null;
    }

    @Override
    public void appcompat$closeGhostCircuitSelector() {
        this.appcompat$ghostCircuitSelectorTarget = null;
    }

    @Inject(
        method = {"func_146979_b(II)V", "drawGuiContainerForegroundLayer(II)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$suppressUnderlyingForegroundWhenSelectorOpen(
        final int mouseX,
        final int mouseY,
        final CallbackInfo ci
    ) {
        if (this.appcompat$ghostCircuitSelectorTarget != null) {
            this.setHoveredSlot(null);
            ci.cancel();
        }
    }

    @Inject(
        method = {"func_73863_a(IIF)V", "drawScreen(IIF)V"},
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$renderGhostCircuitSelectorOverlay(
        final int mouseX,
        final int mouseY,
        final float partialTicks,
        final CallbackInfo ci
    ) {
        final GtGhostCircuitSlotTarget target = this.appcompat$ghostCircuitSelectorTarget;
        if (target != null) {
            GtGhostCircuitSelectorClientBridge.renderOverlay(this, target, mouseX, mouseY);
        }
    }

    @Inject(
        method = {"func_73864_a(III)V", "mouseClicked(III)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$handleSelectorMouseClick(
        final int mouseX,
        final int mouseY,
        final int mouseButton,
        final CallbackInfo ci
    ) {
        final GtGhostCircuitSlotTarget target = this.appcompat$ghostCircuitSelectorTarget;
        if (target != null) {
            if (GtGhostCircuitSelectorClientBridge.handleOverlayMouseClick(this, target, mouseX, mouseY, mouseButton)) {
                this.appcompat$ghostCircuitSelectorTarget = null;
            }
            ci.cancel();
        }
    }

    @Inject(
        method = {"func_146286_b(III)V", "mouseReleased(III)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$consumeSelectorMouseRelease(
        final int mouseX,
        final int mouseY,
        final int state,
        final CallbackInfo ci
    ) {
        if (this.appcompat$ghostCircuitSelectorTarget != null) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"func_146273_a(IIIJ)V", "mouseClickMove(IIIJ)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$consumeSelectorMouseDrag(
        final int mouseX,
        final int mouseY,
        final int clickedMouseButton,
        final long timeSinceLastClick,
        final CallbackInfo ci
    ) {
        if (this.appcompat$ghostCircuitSelectorTarget != null) {
            ci.cancel();
        }
    }

    @Inject(
        method = "mouseWheelMove(III)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$consumeSelectorMouseWheel(
        final int mouseX,
        final int mouseY,
        final int wheelDelta,
        final CallbackInfo ci
    ) {
        if (this.appcompat$ghostCircuitSelectorTarget != null) {
            ci.cancel();
        }
    }

    @Inject(
        method = {"func_73869_a(CI)V", "keyTyped(CI)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$handleSelectorKeyTyped(
        final char typedChar,
        final int keyCode,
        final CallbackInfo ci
    ) {
        if (this.appcompat$ghostCircuitSelectorTarget != null) {
            if (GtGhostCircuitSelectorClientBridge.shouldCloseOnKey(keyCode)) {
                this.appcompat$ghostCircuitSelectorTarget = null;
            }
            ci.cancel();
        }
    }

    @Inject(
        method = {"func_146281_b()V", "onGuiClosed()V"},
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$clearSelectorOnGuiClosed(final CallbackInfo ci) {
        this.appcompat$ghostCircuitSelectorTarget = null;
    }
}
