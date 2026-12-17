package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.utils.MouseData;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import gregtech.common.mui.widget.workbench.RecipeMemorySlot;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes GregTech #2901 {@link RecipeMemorySlot} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>L2:</b> Avoids mutating the live {@code recipeResult} {@link ItemStack} count in-place
 *     during {@code draw(...)}; renders a count-1 copy instead.</li>
 *     <li><b>H7:</b> Keeps server-authoritative sync on lock/delete clicks (still sending the
 *     packet cleanly without diverging on out-of-sync clients).</li>
 * </ul>
 */
@Mixin(value = RecipeMemorySlot.class, remap = false)
public abstract class MixinRecipeMemorySlot {

    @Shadow
    @Final
    private CraftingRecipeMemory memory;

    @Shadow
    @Final
    private int index;

    // L2: Return a defensive copy in draw() so GT's setCount(1)/restore never mutates live recipeResult.
    @Redirect(
        method = "draw(Lcom/cleanroommc/modularui/screen/viewport/ModularGuiContext;Lcom/cleanroommc/modularui/theme/WidgetThemeEntry;)V",
        at = @At(
            value = "INVOKE",
            target = "Lgregtech/common/metatileentities/storage/CraftingRecipeMemory;getRecipeOutputAtIndex(I)Lnet/minecraft/item/ItemStack;"
        ),
        require = 1
    )
    private ItemStack appcompat$copyStackForDraw(final CraftingRecipeMemory mem, final int idx) {
        final ItemStack original = mem.getRecipeOutputAtIndex(idx);
        return original == null || original.isEmpty() ? ItemStack.EMPTY : original.copy();
    }

    // H7: Send MOUSE_CLICK to server without risking permanent client/server divergence; server's
    // revision sync immediately updates both this viewer and all other concurrent viewers.
    @Inject(
        method = "onMousePressed(I)Lcom/cleanroommc/modularui/api/widget/Interactable$Result;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$onMousePressedServerAuthoritative(
        final int mouseButton,
        final CallbackInfoReturnable<Interactable.Result> cir
    ) {
        if (this.memory == null || !this.memory.isValid()) {
            cir.setReturnValue(Interactable.Result.IGNORE);
            return;
        }
        final CraftingRecipeMemory.MemorizedRecipe recipe = this.memory.getRecipeAtIndex(this.index);
        if (recipe == null) {
            cir.setReturnValue(Interactable.Result.IGNORE);
            return;
        }
        final MouseData data = MouseData.create(mouseButton);
        final int slotIndex = this.index;
        this.memory.syncToServer(2, buf -> { // MOUSE_CLICK
            buf.writeByte(slotIndex);
            data.writeToPacket(buf);
        });
        cir.setReturnValue(Interactable.Result.ACCEPT);
    }
}
