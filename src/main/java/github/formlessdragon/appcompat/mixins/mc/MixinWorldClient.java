package github.formlessdragon.appcompat.mixins.mc;

import github.formlessdragon.appcompat.client.ClientSoundGuard;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards {@link WorldClient#playSound(double, double, double, SoundEvent, SoundCategory, float, float, boolean)}
 * against {@code null} {@link SoundEvent} instances before {@code PositionedSoundRecord} is
 * constructed.
 */
@Mixin(WorldClient.class)
public abstract class MixinWorldClient {

    @Inject(
        method = "playSound(DDDLnet/minecraft/util/SoundEvent;Lnet/minecraft/util/SoundCategory;FFZ)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void appcompat$guardNullSoundEvent(
        final double x,
        final double y,
        final double z,
        final SoundEvent soundIn,
        final SoundCategory category,
        final float volume,
        final float pitch,
        final boolean distanceDelay,
        final CallbackInfo ci
    ) {
        if (!ClientSoundGuard.shouldPlaySoundEvent("WorldClient.playSound", soundIn)) {
            ci.cancel();
        }
    }
}
