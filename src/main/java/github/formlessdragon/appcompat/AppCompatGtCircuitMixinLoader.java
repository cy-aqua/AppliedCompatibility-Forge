package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.gtcircuit.GtIntCircuitMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional GregTech #2901 {@code IntCircuitBehaviour} held-circuit sync fix in the
 * late pass (item:148).
 * <p>
 * Queued strictly when {@code gregtech} is loaded, on both physical client and dedicated server,
 * with zero hard references to GregTech, ModularUI, or client-only classes.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatGtCircuitMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of(GtIntCircuitMixinGate.GT_CIRCUIT_MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return GtIntCircuitMixinGate.shouldQueueConfig(mixinConfig);
    }
}
