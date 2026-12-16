package github.formlessdragon.appcompat;

import github.formlessdragon.appcompat.bridge.craftingstation.CraftingStationMixinGate;
import zone.rong.mixinbooter.ILateMixinLoader;

import java.util.List;

/**
 * Queues the optional Crafting Station bugfix mixin configs in the late pass (item:144 / Bug 28):
 * <ul>
 *     <li>{@code appcompat.gtworkbench.mixin.json}: GregTech #2901 {@code MetaTileEntityWorkbench}
 *     fixes, queued only when both {@code gregtech} and {@code modularui} are loaded.</li>
 *     <li>{@code appcompat.craftingstation.mixin.json}: {@code craftingstation-0.1.8a} fixes,
 *     queued only when {@code craftingstation} is loaded.</li>
 * </ul>
 * <p>
 * Implements {@link ILateMixinLoader} without {@code @MixinLoader} so MixinBooter 10.7 discovers
 * and queues each config once instead of twice.
 */
public class AppCompatCraftingStationMixinLoader implements ILateMixinLoader {

    @Override
    public List<String> getMixinConfigs() {
        return List.of(
            CraftingStationMixinGate.GT_WORKBENCH_MIXIN_CONFIG,
            CraftingStationMixinGate.CRAFTING_STATION_MIXIN_CONFIG
        );
    }

    @Override
    public boolean shouldMixinConfigQueue(final String mixinConfig) {
        return CraftingStationMixinGate.shouldQueueConfig(mixinConfig);
    }
}
