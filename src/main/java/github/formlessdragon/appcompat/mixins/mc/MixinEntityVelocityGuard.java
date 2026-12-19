package github.formlessdragon.appcompat.mixins.mc;

import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Post-apply guard mixin for {@link Entity} (item:152 / C-05).
 * <p>
 * Applied only when {@code supermartijn642corelib}'s {@code EntityMixin} is present on the
 * classpath. Runs at priority 2000 so {@code MixinConfigPlugin#postApply} rewrites
 * {@code EntityMixin}'s merged {@code @SideOnly(Side.CLIENT)} {@code Entity#setVelocity} call
 * into direct dual-side {@code motionX/Y/Z} assignments via
 * {@code ServerSideSafetyRuntime#setEntityVelocity}.
 */
@Mixin(value = Entity.class, priority = 2000)
public abstract class MixinEntityVelocityGuard {
}
