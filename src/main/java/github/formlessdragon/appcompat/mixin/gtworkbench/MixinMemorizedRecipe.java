package github.formlessdragon.appcompat.mixin.gtworkbench;

import github.formlessdragon.appcompat.bridge.craftingstation.GtRecipeMemoryPolicy;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link CraftingRecipeMemory.MemorizedRecipe} to {@link GtRecipeMemoryPolicy} without
 * reflection or package-private hacks (item:144 / Bug 28).
 */
@Mixin(value = CraftingRecipeMemory.MemorizedRecipe.class, remap = false)
public abstract class MixinMemorizedRecipe implements GtRecipeMemoryPolicy.MemoryEntry {

    @Shadow
    public int index;

    @Shadow
    public abstract ItemStack getRecipeResult();

    @Shadow
    public abstract boolean isRecipeLocked();

    @Invoker("<init>")
    public static CraftingRecipeMemory.MemorizedRecipe appcompat$create(final int index) {
        throw new AssertionError();
    }

    @Invoker("initialize")
    public abstract void appcompat$initialize(ItemStack result);

    @Invoker("updateCraftingMatrix")
    public abstract void appcompat$updateCraftingMatrix(IItemHandler matrix);

    @Override
    public ItemStack getResultStack() {
        return this.getRecipeResult();
    }

    @Override
    public boolean isLocked() {
        return this.isRecipeLocked();
    }

    @Override
    public int getIndex() {
        return this.index;
    }

    @Override
    public void setIndex(final int index) {
        this.index = index;
    }
}
