package appeng.api.storage;

public interface ISaveProvider {

    default void saveChanges() {
        this.saveChanges(null);
    }

    default void saveChanges(final ICellInventory<?> cellInventory) {
    }
}
