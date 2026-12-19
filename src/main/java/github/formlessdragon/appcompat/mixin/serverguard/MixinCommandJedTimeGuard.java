package github.formlessdragon.appcompat.mixin.serverguard;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Post-apply guard mixin for JustEnoughDimensions {@code CommandJED} (item:152 / C-09).
 * <p>
 * Queued only when both {@code universaltweaks} and {@code justenoughdimensions} are loaded.
 * Runs at priority 2000 so {@link ServerGuardMixinPlugin#postApply} rewrites
 * {@code UTJEDTimeCommandMixin}'s merged {@code @SideOnly(Side.CLIENT)}
 * {@code World#setTotalWorldTime} call into dual-side {@code WorldInfo#setWorldTotalTime}.
 */
@Pseudo
@Mixin(targets = "fi.dy.masa.justenoughdimensions.command.CommandJED", remap = false, priority = 2000)
public abstract class MixinCommandJedTimeGuard {
}
