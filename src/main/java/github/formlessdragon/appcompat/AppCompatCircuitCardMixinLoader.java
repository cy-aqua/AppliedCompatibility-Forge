package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.mixin.circuitcard.CircuitCardMixinPlugin;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues optional {@code ae2gtaddon} circuit-card and encoding-toggle hardening mixins only when
 * {@code ae2gtaddon} is installed.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatCircuitCardMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.circuit-card.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig) && CircuitCardMixinPlugin.isAe2GtAddonLoaded();
    }
}
