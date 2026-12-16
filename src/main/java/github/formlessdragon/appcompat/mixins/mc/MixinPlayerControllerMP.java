package github.formlessdragon.appcompat.mixins.mc;

import github.formlessdragon.appcompat.client.ClientSoundGuard;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards {@link PlayerControllerMP#onPlayerDamageBlock} against blocks whose {@code SoundType}
 * returns a {@code null} hit {@link SoundEvent}, preventing a {@link NullPointerException} inside
 * {@link PositionedSoundRecord}'s constructor.
 */
@Mixin(PlayerControllerMP.class)
public abstract class MixinPlayerControllerMP {

    @Redirect(
        method = "onPlayerDamageBlock(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/util/EnumFacing;)Z",
        at = @At(
            value = "NEW",
            target = "(Lnet/minecraft/util/SoundEvent;Lnet/minecraft/util/SoundCategory;FFLnet/minecraft/util/math/BlockPos;)Lnet/minecraft/client/audio/PositionedSoundRecord;"),
        require = 1)
    private PositionedSoundRecord appcompat$guardDamageBlockSound(
        final SoundEvent soundIn,
        final SoundCategory categoryIn,
        final float volumeIn,
        final float pitchIn,
        final BlockPos pos
    ) {
        return ClientSoundGuard.createBlockHitSound(soundIn, categoryIn, volumeIn, pitchIn, pos);
    }
}
