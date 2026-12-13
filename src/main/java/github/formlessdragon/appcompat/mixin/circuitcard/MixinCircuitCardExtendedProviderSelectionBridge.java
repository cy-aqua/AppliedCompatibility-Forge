package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.container.me.patternencode.ProviderSelectionSession;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Fixes {@code NoSuchMethodError: ProviderSelectionSession.getDirectoryRevision()} in
 * {@code ae2gtaddon}'s {@code ExtendedProviderSelectionBridge} against Supergiant where
 * {@code directoryRevision} is a private field.
 */
@Pseudo
@Mixin(targets = "ae2.container.me.patternencode.ExtendedProviderSelectionBridge", remap = false)
public abstract class MixinCircuitCardExtendedProviderSelectionBridge {

    @Redirect(
        method = "getDirectoryRevision()J",
        at = @At(
            value = "INVOKE",
            target = "Lae2/container/me/patternencode/ProviderSelectionSession;getDirectoryRevision()J"
        ),
        require = 1,
        remap = false
    )
    private long appcompat$redirectGetDirectoryRevision(final ProviderSelectionSession session) {
        return CircuitCardAbiBridge.getDirectoryRevision(session);
    }
}
