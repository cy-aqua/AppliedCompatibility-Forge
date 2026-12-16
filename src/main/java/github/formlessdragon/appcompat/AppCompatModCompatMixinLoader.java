package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.modcompat.ModCompatMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues optional mod-gated and side-safe compatibility mixin configs in the late pass (item:145):
 * <ul>
 *     <li>{@code appcompat.functionalstorage.mixin.json}: FunctionalStorageLegacy AE2Compat /
 *     AE2CapabilityHelper null-capability &amp; AE2S guard (gated on {@code functionalstoragelegacy}).</li>
 *     <li>{@code appcompat.gtterminal.mixin.json}: GregTech Terminal {@code SearchEngine.dispose()}
 *     Java 21 {@code Thread.stop()} -> {@code Thread.interrupt()} redirect (gated on {@code gregtech}).</li>
 *     <li>{@code appcompat.ae2additions.mixin.json}: client-only AE2Additions
 *     {@code WindowsShellNotifier} SDL3 Win32 HWND fallback (gated on client + {@code ae2additions}).</li>
 *     <li>{@code appcompat.gtliteae.mixin.json}: GTLiteCore {@code AEItemSource} AE2S wireless
 *     terminal bridge (gated on {@code gtlitecore} + {@code ae2}).</li>
 * </ul>
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues each config once instead of twice.
 */
public class AppCompatModCompatMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of(
            ModCompatMixinGate.FUNCTIONAL_STORAGE_MIXIN_CONFIG,
            ModCompatMixinGate.GT_TERMINAL_MIXIN_CONFIG,
            ModCompatMixinGate.AE2_ADDITIONS_MIXIN_CONFIG,
            ModCompatMixinGate.GTLITE_AE_MIXIN_CONFIG
        );
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return ModCompatMixinGate.shouldQueueConfig(mixinConfig);
    }
}
