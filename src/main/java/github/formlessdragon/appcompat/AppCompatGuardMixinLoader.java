package github.formlessdragon.appcompat;

import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the GregTech and GTLite safety guards on their own, so a target that is missing from an
 * installation only disables this config.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatGuardMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of("appcompat.guard.mixin.json");
    }
}
