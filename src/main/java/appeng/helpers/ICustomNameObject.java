package appeng.helpers;

public interface ICustomNameObject {
    default boolean hasCustomInventoryName() {
        return false;
    }

    default String getCustomInventoryName() {
        return "";
    }
}
