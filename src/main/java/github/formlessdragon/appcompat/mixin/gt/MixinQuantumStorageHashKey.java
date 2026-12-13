package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.QuantumStorageRawKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler$HashKey")
public abstract class MixinQuantumStorageHashKey implements QuantumStorageRawKey {

    @Shadow(remap = false)
    private Object type;

    @Override
    public Object appcompat$getRawType() {
        return this.type;
    }
}
