package github.formlessdragon.appcompat.mixin.circuitcard;

import ae2.container.me.patternencode.ProviderSelectionSession;
import github.formlessdragon.appcompat.bridge.circuitcard.CircuitCardAbiBridge;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Implements AE2S 1.1.7 {@link ProviderSelectionSession.Host#consumeUploadSource(ItemStack)} and
 * {@link ProviderSelectionSession.Host#restoreUploadSource()} on {@code ae2gtaddon}'s anonymous
 * {@code ExtendedProviderSelectionBridge$1} adapter via its captured {@code val$host}.
 * <p>
 * Without these methods, bind-and-upload actions hit {@link AbstractMethodError} after committing
 * the encoded pattern into the target provider, leaving the source pattern unconsumed (pattern
 * duplication) and breaking rollback on bind failure.
 */
@Pseudo
@Mixin(targets = "ae2.container.me.patternencode.ExtendedProviderSelectionBridge$1", remap = false)
public abstract class MixinCircuitCardExtendedProviderSelectionBridgeHost implements ProviderSelectionSession.Host {

    @Unique
    private ItemStack appcompat$consumedUploadSource;

    @Override
    public boolean consumeUploadSource(final ItemStack pattern) {
        final ItemStack consumed = CircuitCardAbiBridge.consumeExtendedProviderUploadSource(this, pattern);
        if (consumed == null || consumed.isEmpty()) {
            this.appcompat$consumedUploadSource = null;
            return false;
        }
        this.appcompat$consumedUploadSource = consumed;
        return true;
    }

    @Override
    public void restoreUploadSource() {
        final ItemStack toRestore = this.appcompat$consumedUploadSource;
        this.appcompat$consumedUploadSource = null;
        CircuitCardAbiBridge.restoreExtendedProviderUploadSource(this, toRestore);
    }

    @Override
    public void boundUploadComplete() {
        this.appcompat$consumedUploadSource = null;
    }
}
