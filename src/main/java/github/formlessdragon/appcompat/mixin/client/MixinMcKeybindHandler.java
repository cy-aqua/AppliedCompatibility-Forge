package github.formlessdragon.appcompat.mixin.client;

import github.formlessdragon.appcompat.bridge.gtceu.KeyGuardPolicy;
import me.eigenraven.lwjgl3ify.api.InputEvents;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Stops a held key from ticking its binding again on every repeat event.
 * <p>
 * lwjgl3ify runs {@code KeyBinding.onTick} for every key event that is not a release, so holding a key
 * keeps re-arming the press time and bindings fire again after the key is let go. Any {@code REPEATED}
 * event is skipped unconditionally, regardless of whether repeat events or always-repeat keys happen to
 * be left enabled by a mod screen. A press still ticks, the release path and the binding state call
 * ({@code func_74510_a}) are left untouched, so holding a key keeps {@code isKeyDown} true and nothing
 * that waits for a release is affected.
 */
@Mixin(remap = false, targets = "me.eigenraven.lwjgl3ify.client.ClientProxy$McKeybindHandler")
public abstract class MixinMcKeybindHandler {

    @Redirect(
        method = "onKeyEvent(Lme/eigenraven/lwjgl3ify/api/InputEvents$KeyEvent;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/settings/KeyBinding;func_74507_a(I)V",
            remap = false),
        require = 1,
        remap = false)
    private void appcompat$skipRepeatOnTick(int key, InputEvents.KeyEvent event) {
        boolean repeated = event != null && event.action == InputEvents.KeyAction.REPEATED;
        if (KeyGuardPolicy.shouldCallOnTick(repeated)) {
            KeyBinding.onTick(key);
        }
    }
}
