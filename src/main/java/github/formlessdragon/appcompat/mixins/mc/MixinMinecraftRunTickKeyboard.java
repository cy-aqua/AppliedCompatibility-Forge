package github.formlessdragon.appcompat.mixins.mc;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Removes Minecraft's own {@code KeyBinding.onTick} call from the keyboard loop.
 * <p>
 * lwjgl3ify already dispatches {@code KeyBinding.onTick} once per real key press from its keyboard
 * listener, and {@link github.formlessdragon.appcompat.mixin.client.MixinMcKeybindHandler} keeps that
 * path from ticking held-key repeats. Minecraft's {@code runTickKeyboard}
 * ({@code func_184118_az}) additionally ticks the same binding for every press, so a single F9
 * press advanced {@code pressTime} twice and the release or mouse path immediately fired the binding
 * again. The earlier lwjgl3ify redirect only targeted {@code runTick} and never matched this method,
 * so this empty redirect replaces the duplicate tick in {@code runTickKeyboard} only. Key state
 * updates, mouse input, and the release path are left untouched.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftRunTickKeyboard {

    @Redirect(
        method = "runTickKeyboard()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V"),
        require = 1)
    private void appcompat$skipKeyboardOnTick(int key) {
        // Deliberately empty: lwjgl3ify's keyboard listener owns the press tick; Minecraft's
        // keyboard loop must not tick the same binding a second time.
    }
}
