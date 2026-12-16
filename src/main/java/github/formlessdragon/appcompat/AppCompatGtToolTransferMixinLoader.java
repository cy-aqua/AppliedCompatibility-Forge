package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.gttooltransfer.GtToolRecipeTransferMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional GregTech multi-material tool recipe-transfer mixins in the late pass
 * (item:143).
 * <p>
 * Queued only when both {@code ae2} and {@code gregtech} are loaded. Per-mixin gating inside
 * {@code GtToolTransferMixinPlugin} keeps the client-only HEI transfer handler mixin restricted to
 * the physical client with {@code jei} loaded, while allowing the dual-side server packet mixin on
 * dedicated servers without touching JEI/HEI or client classes.
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues the config once instead of twice.
 */
public class AppCompatGtToolTransferMixinLoader implements ILateMixinLoader {

    public static final String MIXIN_CONFIG = "appcompat.gttooltransfer.mixin.json";

    @Override
    public List<String> getMixinConfigs() {
        return List.of(MIXIN_CONFIG);
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return MIXIN_CONFIG.equals(mixinConfig) && GtToolRecipeTransferMixinGate.shouldQueueConfig();
    }
}
