package appeng.api.parts;

import appeng.api.networking.IGridNode;

public interface IPart {

    default IGridNode getExternalFacingNode() {
        return null;
    }
}
