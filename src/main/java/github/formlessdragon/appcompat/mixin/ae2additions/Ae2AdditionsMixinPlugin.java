package github.formlessdragon.appcompat.mixin.ae2additions;

import github.formlessdragon.appcompat.bridge.modcompat.ModCompatMixinGate;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Optional client-only {@link IMixinConfigPlugin} for {@code appcompat.ae2additions.mixin.json}.
 * <p>
 * Gated strictly on physical client and {@code ae2additions} presence, with zero hard links to
 * AE2Additions, SDL, LWJGL, or JNA classes.
 */
public class Ae2AdditionsMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return ModCompatMixinGate.shouldApplyAe2AdditionsMixin(targetClassName, mixinClassName);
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
