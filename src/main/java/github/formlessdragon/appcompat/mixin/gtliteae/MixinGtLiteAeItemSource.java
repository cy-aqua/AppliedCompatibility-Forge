package github.formlessdragon.appcompat.mixin.gtliteae;

import github.formlessdragon.appcompat.bridge.modcompat.GtLiteAeItemSourceBridge;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Replaces GTLiteCore's classic-AE2 {@code AEItemSource.extract} and {@code AEItemSource.insert}
 * implementations (used by {@code MultiblockAutoBuilder}) with {@link GtLiteAeItemSourceBridge}
 * so AE2 Supergiant wireless terminals work cleanly and missing classic AE2 classes never throw
 * uncaught {@link NoClassDefFoundError}.
 */
@Pseudo
@Mixin(targets = "gregtechlite.gtlitecore.integration.appeng.handler.AEItemSource", remap = false)
public abstract class MixinGtLiteAeItemSource {

    @Inject(
        method = "extract(Lnet/minecraft/entity/player/EntityPlayer;Ljava/util/List;)Lnet/minecraft/item/ItemStack;",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$extractFromAe2s(final EntityPlayer player,
                                                  final List<ItemStack> candidates,
                                                  final CallbackInfoReturnable<ItemStack> cir) {
        cir.setReturnValue(GtLiteAeItemSourceBridge.extract(player, candidates));
    }

    @Inject(
        method = "insert(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/item/ItemStack;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1,
        remap = false
    )
    private static void appcompat$insertIntoAe2s(final EntityPlayer player,
                                                 final ItemStack stack,
                                                 final CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(Boolean.valueOf(GtLiteAeItemSourceBridge.insert(player, stack)));
    }
}
