package github.formlessdragon.appcompat.mixin.gt;

import github.formlessdragon.appcompat.bridge.gtceu.QuantumStorageDirectAccess;
import github.formlessdragon.appcompat.bridge.gtceu.QuantumStorageRawKey;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.api.capability.handler.QuantumStorageHandler")
public abstract class MixinQuantumStorageHandler implements QuantumStorageDirectAccess {

    @Shadow(remap = false)
    private LinkedHashMap<?, BigInteger> contents;

    @Override
    public int appcompat$entryCount() {
        return this.contents == null ? 0 : this.contents.size();
    }

    @Override
    public void appcompat$forEachRaw(final BiConsumer<Object, BigInteger> consumer) {
        if (this.contents == null || consumer == null) {
            return;
        }
        for (final Map.Entry<?, BigInteger> entry : this.contents.entrySet()) {
            final Object key = entry.getKey();
            if (key instanceof QuantumStorageRawKey rawKey) {
                consumer.accept(rawKey.appcompat$getRawType(), entry.getValue());
            }
        }
    }
}
