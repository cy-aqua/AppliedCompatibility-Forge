package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Duck interface mixed into package-private {@code QuantumStorageHandler$HashKey} so
 * {@code MixinQuantumStorageHandler} can read the raw stored key without reflection.
 */
public interface QuantumStorageRawKey {

    Object appcompat$getRawType();
}
