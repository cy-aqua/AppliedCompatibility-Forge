package github.formlessdragon.appcompat.mixin.ingameime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Selects the optional JNI facade for IngameImeMixinPlugin.postApply. */
@Pseudo
@Mixin(targets = "com.dhj.ingameime.rust.RustImeLibrary", remap = false)
public abstract class MixinRustImeLibrary {
}
