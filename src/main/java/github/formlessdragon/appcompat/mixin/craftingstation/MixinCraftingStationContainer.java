package github.formlessdragon.appcompat.mixin.craftingstation;

import com.tfar.craftingstation.CraftingInventoryPersistant;
import com.tfar.craftingstation.CraftingStationContainer;
import com.tfar.craftingstation.CraftingStationTile;
import github.formlessdragon.appcompat.bridge.craftingstation.CraftingStationModHelper;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.NonNullList;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.PrintStream;

/**
 * Fixes {@code craftingstation-0.1.8a} {@link CraftingStationContainer} bugs (item:144 Phase 2):
 * <ul>
 *     <li><b>CS-C1:</b> Enforces valid TE, chunk-loaded, same world, and 8-block distance checks
 *     in {@code canInteractWith}.</li>
 *     <li><b>CS-H2:</b> Prevents partial shift-click of output slot 0 from consuming full
 *     ingredients while losing unmerged multi-output items, and rescues any unexpected remainder.</li>
 *     <li><b>CS-H3:</b> Fixes {@code getRemainingItems} fallback to use
 *     {@code CraftingManager.getRemainingItems} instead of always-empty {@code super.stackList}.</li>
 *     <li><b>CS-M2:</b> Silences leftover {@code System.out.println} spam in {@code isBlacklisted}.</li>
 * </ul>
 */
@Mixin(value = CraftingStationContainer.class, remap = false)
public abstract class MixinCraftingStationContainer extends Container {

    @Shadow
    @Final
    public CraftingInventoryPersistant craftMatrix;

    @Shadow
    @Final
    public World world;

    @Shadow
    @Final
    private CraftingStationTile tileEntity;

    @Shadow
    public IRecipe lastRecipe;

    @Shadow
    public boolean hasSideContainer;

    @Shadow
    public int subContainerSize;

    // CS-C1: Replace hardcoded `return true` with proper TE/world/chunk/distance validation.
    @Inject(
        method = {"func_75145_c(Lnet/minecraft/entity/player/EntityPlayer;)Z", "canInteractWith(Lnet/minecraft/entity/player/EntityPlayer;)Z"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$canInteractWithBounds(
        final EntityPlayer player,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        cir.setReturnValue(CraftingStationModHelper.canInteractWith(this.tileEntity, this.world, player));
    }

    // CS-H2: Before shift-clicking output slot 0, verify the entire output stack can fit so
    // partial inventory space never consumes full ingredients and discards unmerged output.
    @Inject(
        method = {"func_82846_b(Lnet/minecraft/entity/player/EntityPlayer;I)Lnet/minecraft/item/ItemStack;", "transferStackInSlot(Lnet/minecraft/entity/player/EntityPlayer;I)Lnet/minecraft/item/ItemStack;"},
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$guardPartialOutputShiftClick(
        final EntityPlayer playerIn,
        final int index,
        final CallbackInfoReturnable<ItemStack> cir
    ) {
        if (index != 0) {
            return;
        }
        if (this.inventorySlots.isEmpty()) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }
        final Slot outputSlot = this.inventorySlots.get(0);
        if (outputSlot == null || !outputSlot.getHasStack()) {
            cir.setReturnValue(ItemStack.EMPTY);
            return;
        }
        final ItemStack output = outputSlot.getStack();
        final int sideStart = 10;
        final int sideEnd = this.hasSideContainer ? 10 + this.subContainerSize : 10;
        final int playerStart = sideEnd;
        final int playerEnd = this.inventorySlots.size();

        if (!CraftingStationModHelper.canFitFullOutput(
            this.inventorySlots, output, sideStart, sideEnd, playerStart, playerEnd
        )) {
            cir.setReturnValue(ItemStack.EMPTY);
        }
    }

    // CS-H2 safety net: if notifySlotAfterTransfer on output slot 0 still has an unmerged
    // remainder, deliver it to the player / drop it instead of overwriting craftResult.
    @Inject(
        method = "notifySlotAfterTransfer(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;Lnet/minecraft/inventory/Slot;)Lnet/minecraft/item/ItemStack;",
        at = @At("RETURN"),
        require = 1
    )
    private void appcompat$rescueUnmergedOutputRemainder(
        final EntityPlayer player,
        final ItemStack stack,
        final ItemStack ret,
        final Slot slot,
        final CallbackInfoReturnable<ItemStack> cir
    ) {
        if (slot != null && !this.inventorySlots.isEmpty() && slot == this.inventorySlots.get(0)
            && stack != null && !stack.isEmpty() && stack.getCount() < ret.getCount()) {
            CraftingStationModHelper.rescueOutputRemainder(player, stack);
        }
    }

    // CS-H3: Use CraftingManager.getRemainingItems fallback instead of empty super.stackList.
    @Inject(
        method = "getRemainingItems()Lnet/minecraft/util/NonNullList;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$getRemainingItemsSafe(final CallbackInfoReturnable<NonNullList<ItemStack>> cir) {
        cir.setReturnValue(CraftingStationModHelper.getRemainingItemsSafe(this.lastRecipe, this.craftMatrix, this.world));
    }

    // CS-M2: Silence leftover debug System.out.println in isBlacklisted.
    @Redirect(
        method = "isBlacklisted(Lnet/minecraft/tileentity/TileEntity;)Z",
        at = @At(
            value = "INVOKE",
            target = "Ljava/io/PrintStream;println(Ljava/lang/Object;)V"
        ),
        require = 1
    )
    private void appcompat$silenceBlacklistDebugSpam(final PrintStream out, final Object value) {
        // Intentionally silent.
    }
}
