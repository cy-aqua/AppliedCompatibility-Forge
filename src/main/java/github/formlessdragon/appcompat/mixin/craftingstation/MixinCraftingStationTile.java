package github.formlessdragon.appcompat.mixin.craftingstation;

import com.tfar.craftingstation.CraftingStationTile;
import net.minecraftforge.items.ItemStackHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes {@code craftingstation-0.1.8a} {@link CraftingStationTile} missing {@code markDirty()}
 * when items are modified in the persistent crafting grid (item:144 Phase 2 CS-H1).
 */
@Mixin(value = CraftingStationTile.class, remap = false)
public abstract class MixinCraftingStationTile {

    @Redirect(
        method = "<init>()V",
        at = @At(
            value = "NEW",
            target = "(I)Lnet/minecraftforge/items/ItemStackHandler;"
        ),
        require = 1
    )
    private ItemStackHandler appcompat$createDirtyMarkingInputHandler(final int size) {
        final CraftingStationTile self = (CraftingStationTile) (Object) this;
        return new ItemStackHandler(size) {
            @Override
            protected void onContentsChanged(final int slot) {
                super.onContentsChanged(slot);
                self.markDirty();
            }
        };
    }
}
