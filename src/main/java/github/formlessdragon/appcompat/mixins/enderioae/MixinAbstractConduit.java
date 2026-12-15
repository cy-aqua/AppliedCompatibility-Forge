package github.formlessdragon.appcompat.mixins.enderioae;

import crazypants.enderio.conduits.conduit.AbstractConduit;
import github.formlessdragon.appcompat.bridge.enderioae.EnderIOConduitDirtyAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = AbstractConduit.class, remap = false)
public abstract class MixinAbstractConduit implements EnderIOConduitDirtyAccess {

    @Shadow(remap = false)
    protected boolean connectionsDirty;

    @Override
    public void appcompat$markConnectionsDirty() {
        this.connectionsDirty = true;
    }
}
