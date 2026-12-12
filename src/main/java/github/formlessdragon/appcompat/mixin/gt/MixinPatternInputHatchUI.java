package github.formlessdragon.appcompat.mixin.gt;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import github.formlessdragon.appcompat.bridge.gtceu.PatternHatchUiBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the Refund Materials button (y=70) and Buffered Materials popup toggle button (y=92) to
 * {@code PartMachineMECraftingPatternInputHatch}'s 199x208 MUI2 interface without modifying
 * {@code clearMachineInventory}.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch")
public abstract class MixinPatternInputHatchUI {

    @Inject(method = "buildUI(Lcom/cleanroommc/modularui/factory/PosGuiData;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;Lcom/cleanroommc/modularui/screen/UISettings;)Lcom/cleanroommc/modularui/screen/ModularPanel;",
        at = @At("RETURN"))
    private void appcompat$addRefundAndBufferedControls(PosGuiData guiData,
                                                        PanelSyncManager syncManager,
                                                        UISettings settings,
                                                        CallbackInfoReturnable<ModularPanel> cir) {
        PatternHatchUiBuilder.enhanceMainPanel(this, cir.getReturnValue(), syncManager);
    }
}
