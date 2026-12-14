package github.formlessdragon.appcompat.mixin.client;

import github.formlessdragon.appcompat.bridge.gtceu.KeyGuardPolicy;
import me.eigenraven.lwjgl3ify.api.InputEvents;
import net.minecraft.client.settings.KeyBinding;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Stops a held key from ticking its binding again while raw key repeats are off.
 * <p>
 * lwjgl3ify runs {@code KeyBinding.onTick} for every key event that is not a release, so holding a key
 * keeps re-arming the press time and bindings fire again after the key is let go. Only a repeat is
 * skipped here, and only while neither repeat switch is on; a press still ticks, the release path and
 * the binding state call are left untouched, so nothing that waits for a release is affected.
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
        if (KeyGuardPolicy.shouldCallOnTick(repeated,
                org.lwjglx.input.Keyboard.areRepeatEventsEnabled(),
                me.eigenraven.lwjgl3ify.core.Config.INPUT_ALWAYS_REPEAT_KEYS)) {
            KeyBinding.onTick(key);
        }
    }
}
