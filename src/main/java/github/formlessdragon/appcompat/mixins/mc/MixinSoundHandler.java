package github.formlessdragon.appcompat.mixins.mc;

import github.formlessdragon.appcompat.client.ClientSoundGuard;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards {@link SoundHandler#playSound} and {@link SoundHandler#playDelayedSound} against
 * {@code null} {@link ISound} instances or sounds with a {@code null} {@code ResourceLocation}.
 */
@Mixin(SoundHandler.class)
public abstract class MixinSoundHandler {

    @Inject(
        method = "playSound(Lnet/minecraft/client/audio/ISound;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void appcompat$guardNullSound(final ISound sound, final CallbackInfo ci) {
        if (!ClientSoundGuard.shouldPlaySound("SoundHandler.playSound", sound)) {
            ci.cancel();
        }
    }

    @Inject(
        method = "playDelayedSound(Lnet/minecraft/client/audio/ISound;I)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1)
    private void appcompat$guardNullDelayedSound(final ISound sound, final int delay, final CallbackInfo ci) {
        if (!ClientSoundGuard.shouldPlaySound("SoundHandler.playDelayedSound", sound)) {
            ci.cancel();
        }
    }
}
