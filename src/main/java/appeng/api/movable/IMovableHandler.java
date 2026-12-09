package appeng.api.movable;

/** Legacy handler that decides whether a tile can move between spatial storage cells. */
public interface IMovableHandler {

    boolean canHandle(Class<? extends net.minecraft.tileentity.TileEntity> tileClass);

    void registerTileEntity();
}