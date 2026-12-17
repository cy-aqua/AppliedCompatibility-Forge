package github.formlessdragon.appcompat.mixin.gtcircuit;

import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitPacketCodec;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSlotTarget;
import github.formlessdragon.appcompat.bridge.gtcircuit.client.GtGhostCircuitSelectorClientBridge;
import gregtech.api.capability.impl.GhostCircuitItemStackHandler;
import gregtech.api.gui.widgets.SlotWidget;
import gregtech.client.utils.TooltipHelper;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Client-only fix for GregTech #2901 legacy MUI1 {@code GhostCircuitSlotWidget} Shift+Left-Click
 * (item:149).
 * <p>
 * Upstream {@code gregtech.api.gui.widgets.GhostCircuitSlotWidget.mouseClicked(III)Z} has an empty
 * {@code if (button == 0 && TooltipHelper.isShiftDown())} branch ({@code pc 16..26 -> goto 129}),
 * swallowing Shift+Left-Click on all singleblock machines ({@code SimpleMachineMetaTileEntity}),
 * {@code MetaTileEntityMEInputBus}, {@code MetaTileEntityMEStockingBus}, GTLite
 * {@code SimpleSteamMachineMetaTileEntity}, and {@code MetaTileEntityMEInputAssembly}.
 * <p>
 * Registered strictly under {@code "client"} in {@code appcompat.gtcircuit.mixin.json} so dedicated
 * servers never load this mixin; selections reuse GregTech's existing server
 * {@code handleClientAction} packets ({@code SET_TO_N = 3} / {@code SET_TO_EMPTY = 2}).
 */
@Pseudo
@Mixin(targets = "gregtech.api.gui.widgets.GhostCircuitSlotWidget", remap = false)
public abstract class MixinGhostCircuitSlotWidget extends SlotWidget implements GtGhostCircuitSlotTarget {

    @Shadow
    private GhostCircuitItemStackHandler circuitInventory;

    private MixinGhostCircuitSlotWidget() {
        super((IItemHandler) null, 0, 0, 0, false, false);
    }

    @Inject(
        method = "mouseClicked(III)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$openSelectorOnShiftLeftClick(
        final int mouseX,
        final int mouseY,
        final int button,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.isMouseOverElement(mouseX, mouseY)
            && this.gui != null
            && this.circuitInventory != null
            && button == 0
            && TooltipHelper.isShiftDown()) {
            GtGhostCircuitSelectorClientBridge.openSelector(this);
            cir.setReturnValue(true);
        }
    }

    @Override
    public int appcompat$getGhostCircuitValue() {
        return this.circuitInventory != null
            ? this.circuitInventory.getCircuitValue()
            : GtGhostCircuitPacketCodec.NO_CONFIG;
    }

    @Override
    public boolean appcompat$applyGhostCircuitSelection(final int circuitValue) {
        if (this.circuitInventory == null || !GtGhostCircuitPacketCodec.isValidCircuitValue(circuitValue)) {
            return false;
        }
        this.circuitInventory.setCircuitValue(circuitValue);
        final int actionId = GtGhostCircuitPacketCodec.actionIdForValue(circuitValue);
        this.writeClientAction(actionId, GtGhostCircuitPacketCodec.writerForValue(circuitValue));
        if (this.consumer != null) {
            this.consumer.accept(this);
        }
        return true;
    }
}
