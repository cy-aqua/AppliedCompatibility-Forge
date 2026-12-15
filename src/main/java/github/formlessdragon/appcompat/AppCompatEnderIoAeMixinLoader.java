package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.enderioae.EnderIOAEMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional EnderIO ME conduit bridge mixins in the late pass, when Forge's mod table is
 * already populated. The early {@code appcompat.mixin.json} config must stay free of mod-gated
 * EnderIO entries.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatEnderIoAeMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.enderioae.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig)
            && AppCompatConfig.enableEnderIOAppliedEnergistics
            && EnderIOAEMixinGate.isEnderIOConduitModLoaded();
    }
}
