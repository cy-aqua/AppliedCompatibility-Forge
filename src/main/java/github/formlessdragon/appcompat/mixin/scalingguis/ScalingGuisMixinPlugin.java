package github.formlessdragon.appcompat.mixin.scalingguis;

import github.formlessdragon.appcompat.bridge.scalingguis.ScalingGuisMixinGate;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Optional {@link IMixinConfigPlugin} for {@code appcompat.scalingguis.mixin.json}.
 * <p>
 * Double-checks the physical client side and {@code scalingguis} mod presence on every query,
 * without referencing any ScalingGUIs or OpenGL classes.
 */
public class ScalingGuisMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return ScalingGuisMixinGate.shouldApplyMixin();
    }

    @Override
    public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(final String targetClassName, final ClassNode targetClass,
                         final String mixinClassName, final IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(final String targetClassName, final ClassNode targetClass,
                          final String mixinClassName, final IMixinInfo mixinInfo) {
    }
}
