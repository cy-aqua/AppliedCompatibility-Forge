package appeng.api.storage;

import java.util.Collections;
import java.util.List;

public interface ICellProvider {

    @SuppressWarnings("rawtypes")
    default List<IMEInventoryHandler> getCellArray(final IStorageChannel channel) {
        return Collections.emptyList();
    }

    default int getPriority() {
        return 0;
    }
}
