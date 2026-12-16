package github.formlessdragon.appcompat.mixin.craftingstation;

import com.tfar.craftingstation.slot.SlotFastCraft;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.SlotCrafting;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes {@code craftingstation-0.1.8a} {@link SlotFastCraft#decrStackSize(int)} double-counting
 * {@code amountCrafted} (incrementing it before calling {@code super.decrStackSize} which already
 * increments {@code amountCrafted}) (item:144 Phase 2 CS-M1).
 */
@Mixin(value = SlotFastCraft.class, remap = false)
public abstract class MixinSlotFastCraft extends SlotCrafting {

    protected MixinSlotFastCraft(
        final EntityPlayer player,
        final InventoryCrafting craftingInventory,
        final IInventory inventoryIn,
        final int slotIndex,
        final int xPosition,
        final int yPosition
    ) {
        super(player, craftingInventory, inventoryIn, slotIndex, xPosition, yPosition);
    }

    @Inject(
        method = {"func_75209_a(I)Lnet/minecraft/item/ItemStack;", "decrStackSize(I)Lnet/minecraft/item/ItemStack;"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$decrStackSizeNoDoubleCount(
        final int amount,
        final CallbackInfoReturnable<ItemStack> cir
    ) {
        cir.setReturnValue(super.decrStackSize(amount));
    }
}
