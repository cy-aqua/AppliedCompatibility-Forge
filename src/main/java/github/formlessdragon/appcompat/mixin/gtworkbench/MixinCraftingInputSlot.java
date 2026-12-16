package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import gregtech.common.mui.widget.workbench.CraftingInputSlot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.ItemHandlerHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes GregTech #2901 {@link CraftingInputSlot} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>M5:</b> Clears stuck-prone static {@code dragging} flag on init/press and prevents
 *     empty-cursor-over-empty-slot drag packet spam caused by
 *     {@code ItemHandlerHelper.canItemStacksStack(EMPTY, EMPTY) == false}.</li>
 * </ul>
 */
@Mixin(value = CraftingInputSlot.class, remap = false)
public abstract class MixinCraftingInputSlot {

    @Shadow
    private static boolean dragging;

    @Shadow
    public abstract ItemStack getStack();

    @Shadow
    public abstract void setStack(ItemStack stack);

    // M5: Clear static dragging whenever a new CraftingInputSlot initializes so a previously closed
    // GUI can never leave dragging stuck true.
    @Inject(method = "onInit()V", at = @At("HEAD"), require = 1)
    private void appcompat$resetDraggingOnInit(final CallbackInfo ci) {
        dragging = false;
    }

    @Inject(
        method = "onMousePressed(I)Lcom/cleanroommc/modularui/api/widget/Interactable$Result;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$onMousePressedSafe(
        final int mouseButton,
        final CallbackInfoReturnable<Interactable.Result> cir
    ) {
        final CraftingInputSlot self = (CraftingInputSlot) (Object) this;
        final SyncHandler sh = self.getSyncHandler();
        if (sh == null || !sh.isValid()) {
            cir.setReturnValue(Interactable.Result.IGNORE);
            return;
        }
        // Always clear stale dragging flag on fresh press so a missed mouse-release never locks clicks.
        dragging = false;

        if (mouseButton == 1) {
            // Right-click clears the ghost slot cleanly if non-empty.
            if (!this.getStack().isEmpty()) {
                this.setStack(ItemStack.EMPTY);
            }
            cir.setReturnValue(Interactable.Result.SUCCESS);
            return;
        }
        if (mouseButton != 0) {
            cir.setReturnValue(Interactable.Result.IGNORE);
            return;
        }
        final ItemStack cursor = sh.getSyncManager().getCursorItem();
        final ItemStack current = this.getStack();
        if (cursor.isEmpty() && current.isEmpty()) {
            // Avoid redundant empty-to-empty sync packet.
            cir.setReturnValue(Interactable.Result.SUCCESS);
            return;
        }
        if (cursor.isEmpty()) {
            this.setStack(ItemStack.EMPTY);
        } else {
            final ItemStack single = cursor.copy();
            single.setCount(1);
            this.setStack(single);
        }
        cir.setReturnValue(Interactable.Result.SUCCESS);
    }

    // M5: Avoid spamming SLOT_CHANGED packets when dragging an empty cursor across empty slots.
    @Inject(method = "lambda$new$1(IJ)Z", at = @At("HEAD"), cancellable = true, require = 1)
    private void appcompat$onMouseDragFilterEmpty(
        final int mouseButton,
        final long timeSinceClick,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        final CraftingInputSlot self = (CraftingInputSlot) (Object) this;
        final SyncHandler sh = self.getSyncHandler();
        if (!self.isHovering() || !dragging || sh == null || !sh.isValid()) {
            cir.setReturnValue(false);
            return;
        }
        final ItemStack cursor = sh.getSyncManager().getCursorItem();
        final ItemStack current = this.getStack();
        if (cursor.isEmpty() && current.isEmpty()) {
            cir.setReturnValue(true);
            return;
        }
        if (!ItemHandlerHelper.canItemStacksStack(cursor, current)) {
            if (cursor.isEmpty()) {
                this.setStack(ItemStack.EMPTY);
            } else {
                final ItemStack single = cursor.copy();
                single.setCount(1);
                this.setStack(single);
            }
        }
        cir.setReturnValue(true);
    }
}
