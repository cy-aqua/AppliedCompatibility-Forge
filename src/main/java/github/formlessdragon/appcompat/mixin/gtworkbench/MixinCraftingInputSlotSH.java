package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.network.NetworkUtils;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fixes GregTech #2901 {@code CraftingInputSlot$InputSyncHandler} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>H9:</b> Clamps server-received ghost slot stacks to count 1.</li>
 *     <li><b>M5:</b> Updates {@code lastStoredItem} in {@code readOnServer} so the next tick's
 *     {@code detectAndSendChanges} does not fire a duplicate {@code onChange} and echo packet back
 *     to the originating client.</li>
 * </ul>
 */
@Mixin(targets = "gregtech.common.mui.widget.workbench.CraftingInputSlot$InputSyncHandler", remap = false)
public abstract class MixinCraftingInputSlotSH {

    @Shadow
    private ItemStack lastStoredItem;

    @Shadow
    public abstract void setStack(ItemStack stack, boolean sync);

    @Inject(
        method = "readOnServer(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnServerClampAndTrack(
        final int id,
        final PacketBuffer buf,
        final CallbackInfo ci
    ) {
        if (id == 1) { // SLOT_CHANGED
            final ItemStack incoming = NetworkUtils.readItemStack(buf);
            final ItemStack sanitized;
            if (incoming == null || incoming.isEmpty()) {
                sanitized = ItemStack.EMPTY;
            } else {
                sanitized = incoming.copy();
                sanitized.setCount(1);
            }
            this.lastStoredItem = sanitized.isEmpty() ? ItemStack.EMPTY : sanitized.copy();
            this.setStack(sanitized, false);
        }
        ci.cancel();
    }
}
