package github.formlessdragon.appcompat.mixin.gttooltransfer;

import ae2.api.stacks.AEItemKey;
import ae2.core.network.serverbound.RecipeTransferPacket;
import ae2.integration.modules.hei.StandardRecipeTransferHandler;
import github.formlessdragon.appcompat.bridge.gttooltransfer.GtToolRecipeTransferClientHelper;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Client-only mixin on AE2 Supergiant's {@link StandardRecipeTransferHandler} that expands
 * GregTech tool slots (which HEI populates with only an undamaged Iron placeholder) with concrete
 * matching {@code IGTTool} {@link AEItemKey}s from the player's inventory, crafting grid slots,
 * and open ME client repo (item:143).
 */
@Mixin(value = StandardRecipeTransferHandler.class, remap = false)
public abstract class MixinStandardRecipeTransferHandler {

    @Shadow
    @Final
    private IRecipeTransferInfo<Container> info;

    @Unique
    private Container appcompat$activeContainer;

    @Unique
    private EntityPlayer appcompat$activePlayer;

    @Unique
    private List<Slot> appcompat$activeRecipeSlots;

    @Inject(
        method = "transferRecipe(Lnet/minecraft/inventory/Container;Lmezz/jei/api/gui/IRecipeLayout;Lnet/minecraft/entity/player/EntityPlayer;ZZ)Lmezz/jei/api/recipe/transfer/IRecipeTransferError;",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginGtToolTransferContext(final Container container,
                                                      final IRecipeLayout recipeLayout,
                                                      final EntityPlayer player,
                                                      final boolean maxTransfer,
                                                      final boolean doTransfer,
                                                      final CallbackInfoReturnable<IRecipeTransferError> cir) {
        this.appcompat$activeContainer = container;
        this.appcompat$activePlayer = player;
        this.appcompat$activeRecipeSlots = null;
    }

    @Inject(
        method = "transferRecipe(Lnet/minecraft/inventory/Container;Lmezz/jei/api/gui/IRecipeLayout;Lnet/minecraft/entity/player/EntityPlayer;ZZ)Lmezz/jei/api/recipe/transfer/IRecipeTransferError;",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endGtToolTransferContext(final Container container,
                                                    final IRecipeLayout recipeLayout,
                                                    final EntityPlayer player,
                                                    final boolean maxTransfer,
                                                    final boolean doTransfer,
                                                    final CallbackInfoReturnable<IRecipeTransferError> cir) {
        this.appcompat$activeContainer = null;
        this.appcompat$activePlayer = null;
        this.appcompat$activeRecipeSlots = null;
    }

    @Redirect(
        method = "transferRecipe(Lnet/minecraft/inventory/Container;Lmezz/jei/api/gui/IRecipeLayout;Lnet/minecraft/entity/player/EntityPlayer;ZZ)Lmezz/jei/api/recipe/transfer/IRecipeTransferError;",
        at = @At(
            value = "NEW",
            target = "(IILjava/util/List;)Lae2/core/network/serverbound/RecipeTransferPacket$Input;"
        ),
        require = 1,
        remap = false
    )
    private RecipeTransferPacket.Input appcompat$expandGtToolCandidates(final int targetSlot,
                                                                        final int amount,
                                                                        final List<AEItemKey> candidates) {
        final Container container = this.appcompat$activeContainer;
        final EntityPlayer player = this.appcompat$activePlayer;
        if (container != null && player != null && GtToolRecipeTransferClientHelper.hasGtToolCandidate(candidates)) {
            List<Slot> recipeSlots = this.appcompat$activeRecipeSlots;
            if (recipeSlots == null && this.info != null) {
                recipeSlots = this.info.getRecipeSlots(container);
                this.appcompat$activeRecipeSlots = recipeSlots;
            }
            final List<AEItemKey> expanded = GtToolRecipeTransferClientHelper.expandClientCandidates(
                container, player, recipeSlots, targetSlot, candidates);
            return new RecipeTransferPacket.Input(targetSlot, amount, expanded);
        }
        return new RecipeTransferPacket.Input(targetSlot, amount, candidates);
    }
}
