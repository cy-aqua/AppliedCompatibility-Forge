package github.formlessdragon.appcompat.mixin.ymadditions;

import github.formlessdragon.appcompat.bridge.ymadditions.YmAdditionsGuardHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Corrects the displayed idle power unit in {@code ymadditions}'s {@code GuiNetworkHubCore}
 * from {@code "RF/t"} to {@code "AE/t"} without modifying the upstream jar.
 */
@Pseudo
@Mixin(targets = "com.xinyihl.ymadditions.client.gui.GuiNetworkHubCore", remap = false)
public abstract class MixinGuiNetworkHubCore {

    @ModifyArg(
        method = {"func_146979_b(II)V", "drawGuiContainerForegroundLayer(II)V"},
        at = @At(
            value = "INVOKE",
            target = "Lcom/xinyihl/ymadditions/client/control/StringRenderUtil;drawString(Lnet/minecraft/client/gui/FontRenderer;Ljava/lang/String;IIIF)I",
            ordinal = 5
        ),
        index = 1,
        require = 1,
        remap = false
    )
    private String appcompat$replacePowerUnitRfWithAe(final String text) {
        return YmAdditionsGuardHelper.replacePowerUnitRfWithAe(text);
    }
}
