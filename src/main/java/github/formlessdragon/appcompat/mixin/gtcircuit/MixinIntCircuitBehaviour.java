package github.formlessdragon.appcompat.mixin.gtcircuit;

import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.factory.HandGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.MouseData;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtIntCircuitRuntimeBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes GregTech #2901 {@code IntCircuitBehaviour.lambda$buildUI$0} (item:148).
 * <p>
 * Upstream calls {@code Interactable.hasShiftDown()} ({@code GuiScreen.isShiftKeyDown()},
 * {@code @SideOnly(Side.CLIENT)}) at bytecode offset 25 before {@code EntityPlayer.setHeldItem}
 * at offsets 35..45 inside a shared client+server {@code InteractionSyncHandler} callback, throwing
 * {@code NoClassDefFoundError: net/minecraft/client/gui/GuiScreen} on dedicated servers so the
 * server never updates the held circuit and the client reverts on the next inventory sync.
 * <p>
 * This injection cancels the original lambda at {@code HEAD} and delegates to
 * {@link GtIntCircuitRuntimeBridge#handleCircuitSelection}, which reads {@link MouseData#shift} /
 * {@link MouseData#isClient()}, validates the held circuit stack, restricts preview/close calls to
 * the client, and flushes server inventory synchronization.
 */
@Pseudo
@Mixin(targets = "gregtech.common.items.behaviors.IntCircuitBehaviour", remap = false)
public abstract class MixinIntCircuitBehaviour {

    @Inject(
        method = "lambda$buildUI$0(ILcom/cleanroommc/modularui/factory/HandGuiData;Lcom/cleanroommc/modularui/drawable/ItemDrawable;Lcom/cleanroommc/modularui/screen/ModularPanel;Lcom/cleanroommc/modularui/utils/MouseData;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$fixHeldCircuitSelectionSync(
        final int finalI,
        final HandGuiData guiData,
        final ItemDrawable circuitPreview,
        final ModularPanel panel,
        final MouseData mouseData,
        final CallbackInfo ci
    ) {
        ci.cancel();
        GtIntCircuitRuntimeBridge.handleCircuitSelection(finalI, guiData, circuitPreview, panel, mouseData);
    }
}
