package github.formlessdragon.appcompat.mixin.ingameime;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/** Selects only IngameIME's synthetic screen input for the text buffer bridge. */
@Pseudo
@Mixin(targets = "com.dhj.ingameime.control.AbstractControl", remap = false)
public abstract class MixinAbstractControl {
}
