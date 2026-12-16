package github.formlessdragon.appcompat.mixin.craftingstation;

import com.tfar.craftingstation.client.CraftingStationScreen;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraftforge.items.VanillaDoubleChestItemHandler;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards {@code craftingstation-0.1.8a} {@link CraftingStationScreen} constructor from
 * unconditionally clearing {@code TileEntityChest.doubleChestHandler} on valid adjacent chests on
 * the client (item:144 Phase 2 CS-L1).
 */
@Mixin(value = CraftingStationScreen.class, remap = false)
public abstract class MixinCraftingStationScreen {

    @Redirect(
        method = "<init>(Lcom/tfar/craftingstation/CraftingStationContainer;)V",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/tileentity/TileEntityChest;doubleChestHandler:Lnet/minecraftforge/items/VanillaDoubleChestItemHandler;",
            opcode = Opcodes.PUTFIELD
        ),
        require = 1
    )
    private void appcompat$guardClientDoubleChestMutation(
        final TileEntityChest chest,
        final VanillaDoubleChestItemHandler value
    ) {
        // Only clear the cached double-chest handler if it is actually stale/needsRefresh, rather
        // than unconditionally mutating another TileEntity's field on every GUI open.
        if (chest.doubleChestHandler != null && chest.doubleChestHandler.needsRefresh()) {
            chest.doubleChestHandler = value;
        }
    }
}
