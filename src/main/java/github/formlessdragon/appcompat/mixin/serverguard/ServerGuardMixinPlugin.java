package github.formlessdragon.appcompat.mixin.serverguard;

import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyGate;
import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyPatcher;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Optional {@link IMixinConfigPlugin} for {@code appcompat.serverguard.mixin.json} (item:152).
 * <p>
 * Contains zero hard references to optional mods or client-only classes.
 */
public class ServerGuardMixinPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(final String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
        return ServerSideSafetyGate.shouldApplyLateServerGuardMixin(targetClassName, mixinClassName);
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
        if (mixinClassName != null && mixinClassName.endsWith(".MixinCommandJedTimeGuard")) {
            ServerSideSafetyPatcher.patchCommandTimeClassNode(targetClass);
        }
    }
}
