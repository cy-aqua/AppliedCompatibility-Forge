package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.util.DimensionalBlockPos;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes {@code NoSuchMethodError: DimensionalBlockPos.getPos()} in {@code ae2gtaddon}'s
 * {@code ExtendedEncodingTermPart.openEncodingTermGui} against Supergiant's Java {@code record}
 * {@link DimensionalBlockPos#pos()}.
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.parts.ExtendedEncodingTermPart", remap = false)
public abstract class MixinCircuitCardExtendedEncodingTermPart {

    @Redirect(
        method = "openEncodingTermGui(Lnet/minecraft/entity/player/EntityPlayer;Z)V",
        at = @At(
            value = "INVOKE",
            target = "Lae2/api/util/DimensionalBlockPos;getPos()Lnet/minecraft/util/math/BlockPos;"
        ),
        require = 1,
        remap = false
    )
    private BlockPos appcompat$redirectDimensionalBlockPosGetPos(final DimensionalBlockPos location) {
        return location.pos();
    }
}
