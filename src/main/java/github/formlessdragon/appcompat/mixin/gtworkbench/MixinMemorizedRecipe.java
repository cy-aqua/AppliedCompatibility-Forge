package github.formlessdragon.appcompat.mixin.gtworkbench;

import github.formlessdragon.appcompat.bridge.craftingstation.GtRecipeMemoryPolicy;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.MemorizedRecipeBridge;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes {@link CraftingRecipeMemory.MemorizedRecipe} via the non-mixin
 * {@link MemorizedRecipeBridge} (extending {@link GtRecipeMemoryPolicy.MemoryEntry}) so callers
 * never reference this {@code @Mixin} class at runtime (item:144 / Bug 28).
 */
@Mixin(value = CraftingRecipeMemory.MemorizedRecipe.class, remap = false)
public abstract class MixinMemorizedRecipe implements MemorizedRecipeBridge {

    @Shadow
    public int index;

    @Shadow
    public abstract ItemStack getRecipeResult();

    @Shadow
    public abstract boolean isRecipeLocked();

    @Invoker("initialize")
    protected abstract void appcompat$invokeInitialize(ItemStack result);

    @Invoker("updateCraftingMatrix")
    protected abstract void appcompat$invokeUpdateCraftingMatrix(IItemHandler matrix);

    @Override
    public void appcompat$initialize(final ItemStack result) {
        this.appcompat$invokeInitialize(result);
    }

    @Override
    public void appcompat$updateCraftingMatrix(final IItemHandler matrix) {
        this.appcompat$invokeUpdateCraftingMatrix(matrix);
    }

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
