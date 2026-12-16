package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.OutputSlotBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchHelper;
import gregtech.common.metatileentities.storage.CraftingRecipeLogic;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes GregTech #2901 {@code CraftingOutputSlot$CraftingOutputMS} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>C4:</b> Allows rebinding to per-session {@link CraftingRecipeLogic} and
 *     {@link CraftingRecipeMemory}.</li>
 *     <li><b>M8:</b> Rejects empty output in {@code canTakeStack} even when cursor is empty.</li>
 *     <li><b>L3:</b> Removes redundant self-write in {@code putStack}.</li>
 * </ul>
 */
@Mixin(targets = "gregtech.common.mui.widget.workbench.CraftingOutputSlot$CraftingOutputMS", remap = false)
public abstract class MixinCraftingOutputMS extends ModularSlot implements OutputSlotBridge {

    protected MixinCraftingOutputMS(final IItemHandler itemHandler, final int index) {
        super(itemHandler, index);
    }

    @Shadow
    @Final
    @Mutable
    private CraftingRecipeLogic recipeLogic;

    @Shadow
    @Final
    @Mutable
    private CraftingRecipeMemory recipeMemory;

    @Shadow
    public abstract void notifyRecipePerformed(ItemStack stack);

    @Override
    public void appcompat$rebindSession(final Object sessionLogic, final Object sessionMemory) {
        if (sessionLogic instanceof CraftingRecipeLogic logic) {
            this.recipeLogic = logic;
        }
        if (sessionMemory instanceof CraftingRecipeMemory memory) {
            this.recipeMemory = memory;
        }
    }

    @Override
    public void appcompat$notifyRecipePerformed(final ItemStack craftedStack) {
        this.notifyRecipePerformed(craftedStack);
    }

    // M8: Never report canTakeStack == true for an empty output stack.
    @Inject(
        method = {"func_82869_a(Lnet/minecraft/entity/player/EntityPlayer;)Z", "canTakeStack(Lnet/minecraft/entity/player/EntityPlayer;)Z"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$canTakeStackNonEmpty(
        final EntityPlayer playerIn,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        final ItemStack curStack = playerIn != null ? playerIn.inventory.getItemStack() : ItemStack.EMPTY;
        final ItemStack outStack = this.getStack();
        cir.setReturnValue(GtWorkbenchHelper.canTakeOutputToCursor(curStack, outStack));
    }

    // L3: Clean no-op for putStack on output slot instead of redundant self-write.
    @Inject(
        method = {"func_75215_d(Lnet/minecraft/item/ItemStack;)V", "putStack(Lnet/minecraft/item/ItemStack;)V"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$putStackNoOp(final ItemStack stack, final CallbackInfo ci) {
        ci.cancel();
    }
}
