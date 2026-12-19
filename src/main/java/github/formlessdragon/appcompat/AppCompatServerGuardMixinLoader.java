package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.serverguard.ServerSideSafetyGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues optional late-phase dedicated-server safety mixins (item:152).
 * <p>
 * Currently guards UniversalTweaks' {@code UTJEDTimeCommandMixin} targeting
 * {@code fi.dy.masa.justenoughdimensions.command.CommandJED} when both {@code universaltweaks}
 * and {@code justenoughdimensions} are loaded.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatServerGuardMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of(ServerSideSafetyGate.SERVER_GUARD_MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return ServerSideSafetyGate.shouldQueueLateServerGuardConfig(mixinConfig);
    }
}
