package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.mixin.ymadditions.YmAdditionsMixinPlugin;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues optional runtime safety guards for {@code ymadditions} only when that mod is installed.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatYmAdditionsMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.ymadditions.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig) && YmAdditionsMixinPlugin.isYmAdditionsLoaded();
    }
}
