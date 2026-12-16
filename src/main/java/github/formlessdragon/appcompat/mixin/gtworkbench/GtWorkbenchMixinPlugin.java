package github.formlessdragon.appcompat.mixin.gtworkbench;

import github.formlessdragon.appcompat.bridge.craftingstation.CraftingStationMixinGate;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Optional {@link IMixinConfigPlugin} for {@code appcompat.gtworkbench.mixin.json} (item:144).
 * <p>
 * References zero GregTech, ModularUI, or client-only types so it is safe on dedicated servers and
 * installations without GregTech/ModularUI.
 */
public class GtWorkbenchMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return CraftingStationMixinGate.shouldApplyGtWorkbenchMixin(targetClassName, mixinClassName);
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
