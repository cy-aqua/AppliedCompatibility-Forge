package github.formlessdragon.appcompat.mixins.mc;

import net.minecraft.command.CommandTime;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply guard mixin for {@link CommandTime} (item:152 / C-09).
 * <p>
 * Applied only when UniversalTweaks' {@code UTTimeCommandMixin} is present on the classpath.
 * Runs at priority 2000 so {@code MixinConfigPlugin#postApply} rewrites {@code UTTimeCommandMixin}'s
 * merged {@code @SideOnly(Side.CLIENT)} {@code World#setTotalWorldTime} call into dual-side
 * {@code WorldInfo#setWorldTotalTime} via {@code ServerSideSafetyRuntime#setWorldTotalTime}.
 */
@Mixin(value = CommandTime.class, priority = 2000)
public abstract class MixinCommandTimeGuard {
}
