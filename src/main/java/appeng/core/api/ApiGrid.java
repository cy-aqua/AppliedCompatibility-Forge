package appeng.core.api;

import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHelper;
import appeng.api.networking.IGridNode;

public class ApiGrid implements IGridHelper {

    @Override
    public IGridNode createGridNode(final IGridBlock gridBlock) {
        if (gridBlock == null) {
            throw new IllegalArgumentException("Legacy AE grid block is required");
        }
        throw new IllegalStateException("Legacy AE grid node creation is not registered for "
            + gridBlock.getMachine().getClass().getName());
    }
}