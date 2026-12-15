package github.formlessdragon.appcompat.mixins.mc;

import github.formlessdragon.appcompat.bridge.gtceu.KeyGuardPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import org.lwjgl.input.Keyboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
 * raw event key is not positive. The screen state is sampled at the start of each keyboard event,
 * before {@code GuiScreen.handleKeyboardInput} and the Esc menu branch can change
 * {@code currentScreen}; otherwise a GUI callback closing the screen would make a positive key look
 * handled and be swallowed, while opening the menu with Esc would make an already handled press tick
 * again. {@link KeyGuardPolicy#shouldForwardRunTickOnTick(boolean, int)} receives that entry sample
 * and the raw {@code Keyboard.getEventKey()}; allow-user-input screens and
 * {@code Keyboard.addCharEvent} virtual presses (raw key zero, vanilla key {@code character + 256})
 * are forwarded, and only presses lwjgl3ify already handled are skipped. Key state updates, mouse
 * input, and the release path stay untouched.
 */
@Mixin(Minecraft.class)
public abstract class MixinMinecraftRunTickKeyboard {

    /** {@code currentScreen != null} sampled at event entry, before GUI or Esc can change it. */
    @Unique
    private boolean appcompat$entryHasScreen;

    @Inject(
        method = "runTickKeyboard()V",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/input/Keyboard;getEventKey()I",
            ordinal = 0,
            shift = At.Shift.BEFORE,
            remap = false),
        require = 1)
    private void appcompat$captureEntryScreen(CallbackInfo ci) {
        final Minecraft minecraft = Minecraft.getMinecraft();
        this.appcompat$entryHasScreen = minecraft.currentScreen != null;
    }

    @Redirect(
        method = "runTickKeyboard()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/settings/KeyBinding;onTick(I)V"),
        require = 1)
    private void appcompat$guardKeyboardOnTick(int key) {
        if (KeyGuardPolicy.shouldForwardRunTickOnTick(this.appcompat$entryHasScreen, Keyboard.getEventKey())) {
            KeyBinding.onTick(key);
        }
    }
}
