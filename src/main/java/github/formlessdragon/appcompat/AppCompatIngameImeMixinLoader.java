package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.ingameime.IngameImeMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional client-only IngameIME SDL3 HWND bridge in the late pass.
 * <p>
 * The config is queued only on the client and only when {@code ingameime} is loaded. This class
 * never references IngameIME, SDL, or lwjgl3ify classes, so a dedicated server or an installation
 * without IngameIME cannot hit {@code NoClassDefFoundError} while discovering late mixins.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatIngameImeMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.ingameime.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig) && IngameImeMixinGate.shouldQueue();
    }
}
