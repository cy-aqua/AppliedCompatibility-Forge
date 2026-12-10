package github.formlessdragon.appcompat.mixins.gtceu;

import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import java.util.ArrayList;
import java.util.Iterator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Sort only the refresh snapshot: GT retains extraction, filters, slot writes and clearing. */
@Mixin(targets = {
    "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingBus",
    "gregtech.common.metatileentities.multi.multiblockpart.appeng.MetaTileEntityMEStockingHatch"
}, remap = false)
public abstract class MixinStockingOrder {
    @Redirect(method = "refreshList()V", at = @At(value = "INVOKE",
        target = "Lappeng/api/storage/data/IItemList;iterator()Ljava/util/Iterator;"), require = 1)
    private Iterator<?> appcompat$descendingStock(IItemList<?> storage) {
        var snapshot = new ArrayList<IAEStack<?>>();
        for (var stack : storage) snapshot.add(stack);
        // List.sort is stable: equal quantities retain the network's encounter order.
        snapshot.sort((a, b) -> Long.compare(b.getStackSize(), a.getStackSize()));
        return snapshot.iterator();
    }
}
