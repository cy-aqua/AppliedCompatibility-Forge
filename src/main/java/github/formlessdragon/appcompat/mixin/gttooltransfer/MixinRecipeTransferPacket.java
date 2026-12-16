package github.formlessdragon.appcompat.mixin.gttooltransfer;

import ae2.api.integrations.recipetransfer.RecipeTransferSource;
import ae2.api.stacks.AEItemKey;
import ae2.core.network.serverbound.RecipeTransferPacket;
import github.formlessdragon.appcompat.bridge.gttooltransfer.GtToolRecipeTransferServerHelper;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Predicate;

/**
 * Dual-side server mixin on AE2 Supergiant's {@link RecipeTransferPacket} that expands GregTech
 * tool candidate lists with concrete matching {@code IGTTool} {@link AEItemKey}s from the target
 * slot, player inventory, and active wireless ME storage ({@code FuzzyMode.IGNORE_ALL}) before
 * {@code selectCandidates} runs (item:143).
 */
@Mixin(value = RecipeTransferPacket.class, remap = false)
public abstract class MixinRecipeTransferPacket {

    @Unique
    private EntityPlayerMP appcompat$activePlayer;

    @Shadow(remap = false)
    private static AEItemKey[] selectCandidates(final List<RecipeTransferPacket.Input> inputs,
                                                final Container container,
                                                final RecipeTransferSource source,
                                                final Predicate<AEItemKey> craftable) {
        throw new AssertionError();
    }

    @Inject(
        method = "handleServer(Lnet/minecraft/entity/player/EntityPlayerMP;)V",
        at = @At("HEAD"),
        require = 1,
        remap = false
    )
    private void appcompat$beginServerTransferContext(final EntityPlayerMP player, final CallbackInfo ci) {
        this.appcompat$activePlayer = player;
    }

    @Inject(
        method = "handleServer(Lnet/minecraft/entity/player/EntityPlayerMP;)V",
        at = @At("RETURN"),
        require = 1,
        remap = false
    )
    private void appcompat$endServerTransferContext(final EntityPlayerMP player, final CallbackInfo ci) {
        this.appcompat$activePlayer = null;
    }

    @Redirect(
        method = "handleServer(Lnet/minecraft/entity/player/EntityPlayerMP;)V",
        at = @At(
            value = "INVOKE",
            target = "Lae2/core/network/serverbound/RecipeTransferPacket;selectCandidates(Ljava/util/List;Lnet/minecraft/inventory/Container;Lae2/api/integrations/recipetransfer/RecipeTransferSource;Ljava/util/function/Predicate;)[Lae2/api/stacks/AEItemKey;"
        ),
        require = 1,
        remap = false
    )
    private AEItemKey[] appcompat$expandGtToolServerCandidates(final List<RecipeTransferPacket.Input> inputs,
                                                               final Container container,
                                                               final RecipeTransferSource source,
                                                               final Predicate<AEItemKey> craftable) {
        final List<RecipeTransferPacket.Input> expanded = GtToolRecipeTransferServerHelper.expandServerInputs(
            inputs, container, this.appcompat$activePlayer);
        return selectCandidates(expanded, container, source, craftable);
    }
}
