package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.scalingguis.ScalingGuisMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional client-only ScalingGUIs tooltip matrix-stack guard in the late pass.
 * <p>
 * The config is queued only on the physical client and only when {@code scalingguis} is loaded.
 * This class never references ScalingGUIs, Obscure Tooltips, or OpenGL classes, so a dedicated
 * server or an installation without ScalingGUIs cannot hit {@code NoClassDefFoundError} while
 * discovering late mixins.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatScalingGuisMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.scalingguis.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig) && ScalingGuisMixinGate.shouldQueue();
    }
}
