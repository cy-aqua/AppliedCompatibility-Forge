package appeng.core.api;

import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHelper;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOGridBlockAccess;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOLegacyGridNode;

public class ApiGrid implements IGridHelper {

    @Override
    public IGridNode createGridNode(final IGridBlock gridBlock) {
        if (gridBlock == null) {
            throw new IllegalArgumentException("Legacy AE grid block is required");
        }
        if (gridBlock instanceof EnderIOGridBlockAccess access) {
            return new EnderIOLegacyGridNode(gridBlock, access);
        }
        // Do not fail while describing an unknown grid block if its machine class belongs to an absent mod.
        String owner;
        try {
            final IGridHost machine = gridBlock.getMachine();
            owner = machine == null ? "null" : machine.getClass().getName();
        } catch (final RuntimeException | LinkageError failure) {
            owner = gridBlock.getClass().getName();
        }
        throw new IllegalStateException("Legacy AE grid node creation is not registered for " + owner);
    }
}
