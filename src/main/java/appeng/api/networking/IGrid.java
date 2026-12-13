package appeng.api.networking;

import appeng.api.networking.events.MENetworkEvent;
import appeng.api.util.IReadOnlyCollection;

public interface IGrid {

    MENetworkEvent postEvent(MENetworkEvent ev);

    IGridCache getCache(Class<? extends IGridCache> iface);

    IReadOnlyCollection<IGridNode> getNodes();
}
