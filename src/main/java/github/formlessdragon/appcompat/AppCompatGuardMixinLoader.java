package github.formlessdragon.appcompat;

import zone.rong.mixinbooter.ILateMixinLoader;
import zone.rong.mixinbooter.MixinLoader;

import java.util.List;

/**
 * Queues the GregTech and GTLite safety guards (share refusal and simulated extraction) on their own,
 * so a target that is missing from an installation only disables this config.
 */
@MixinLoader
public class AppCompatGuardMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of("appcompat.guard.mixin.json");
    }
}