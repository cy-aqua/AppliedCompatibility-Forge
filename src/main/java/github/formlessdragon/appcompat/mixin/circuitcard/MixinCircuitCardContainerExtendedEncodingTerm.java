package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.api.storage.ITerminalHost;
import ae2.container.GuiIds;
import ae2.container.implementations.PatternModifierPanel;
import ae2.container.me.common.ContainerMEStorage;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import it.unimi.dsi.fastutil.shorts.ShortSet;
import net.minecraft.entity.player.InventoryPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes two ABI mismatches in {@code ae2gtaddon}'s {@code ContainerExtendedEncodingTerm} against
 * Supergiant:
 * <ol>
 *     <li>Redirects removed {@code PatternModifierPanel.consumeBlankPattern()} to
 *     {@link PatternModifierPanel#findBlankPatternSlot()}.</li>
 *     <li>Overrides {@link ContainerMEStorage#onServerDataSync(ShortSet)} with Supergiant's
 *     relocated {@code ae2.shadow.fastutil.shorts.ShortSet} descriptor so client mode/slot/recipe
 *     syncs execute properly instead of silently missing the override.</li>
 * </ol>
 */
@Pseudo
@Mixin(targets = "com.formlessDragon.ae2gtaddon.container.ContainerExtendedEncodingTerm", remap = false)
public abstract class MixinCircuitCardContainerExtendedEncodingTerm extends ContainerMEStorage {

    protected MixinCircuitCardContainerExtendedEncodingTerm(final GuiIds.GuiKey guiKey,
                                                            final InventoryPlayer ip,
                                                            final ITerminalHost host) {
        super(guiKey, ip, host);
    }

    @Redirect(
        method = "consumeBlankPatternForEncoding()Z",
        at = @At(
            value = "INVOKE",
            target = "Lae2/container/implementations/PatternModifierPanel;consumeBlankPattern()Z"
        ),
        require = 1,
        remap = false
    )
    private boolean appcompat$redirectConsumeBlankPattern(final PatternModifierPanel panel) {
        return CircuitCardAbiBridge.consumeBlankPattern(panel);
    }

    @Override
    public void onServerDataSync(final ShortSet data) {
        super.onServerDataSync(data);
        CircuitCardAbiBridge.syncExtendedEncodingContainerClientState(this, data);
    }
}
