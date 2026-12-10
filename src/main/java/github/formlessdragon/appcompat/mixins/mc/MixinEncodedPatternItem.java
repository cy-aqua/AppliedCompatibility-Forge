package github.formlessdragon.appcompat.mixins.mc;
import ae2.crafting.pattern.EncodedPatternItem;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import github.formlessdragon.appcompat.bridge.gtceu.LegacyPatternDetails;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
@Mixin(value = EncodedPatternItem.class, remap = false)
public abstract class MixinEncodedPatternItem implements ICraftingPatternItem {
    public ICraftingPatternDetails getPatternForItem(ItemStack stack, World world) {
        return LegacyPatternDetails.decode(stack, world);
    }
}
