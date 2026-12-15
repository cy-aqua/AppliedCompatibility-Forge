package github.formlessdragon.appcompat.mixins.mc;

import github.formlessdragon.appcompat.bridge.gtceu.KeyGuardPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Guards Minecraft's own {@code KeyBinding.onTick} call in the keyboard loop against double ticking.
 * <p>
 * lwjgl3ify dispatches {@code KeyBinding.onTick} once per real key press from its keyboard listener,
 * and {@link github.formlessdragon.appcompat.mixin.client.MixinMcKeybindHandler} keeps that path from
 * ticking held-key repeats. Minecraft's {@code runTickKeyboard} ({@code func_184118_az}) additionally
 * ticks the same binding for every press, so a single F9 press advanced {@code pressTime} twice and
 * the release or mouse path immediately fired the binding again. The earlier lwjgl3ify redirect only
 * targeted {@code runTick} and never matched this method.
 * <p>
 * The redirect is conditional because lwjgl3ify skips its listener while a screen is open or when the
 * raw event key is not positive. In those cases the vanilla keyboard loop is the only path that ticks
 * the binding (allow-user-input screens and {@code Keyboard.addCharEvent} virtual presses whose raw
 * key is zero and whose {@code character + 256} key reaches this call), so
 * {@link KeyGuardPolicy#shouldForwardRunTickOnTick(boolean, int)} forwards them. Only presses that
 * lwjgl3ify already handled are skipped. Key state updates, mouse input, and the release path stay
 * untouched.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftRunTickKeyboard {

    @Redirect(
        method = "runTickKeyboard()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V"),
        require = 1)
    private void appcompat$guardKeyboardOnTick(int key) {
        final Minecraft minecraft = Minecraft.getMinecraft();
        if (KeyGuardPolicy.shouldForwardRunTickOnTick(
            minecraft.currentScreen != null,
            Keyboard.getEventKey()
        )) {
            KeyBinding.onTick(key);
        }
    }
}
