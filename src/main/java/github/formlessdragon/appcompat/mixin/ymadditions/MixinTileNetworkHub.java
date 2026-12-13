package github.formlessdragon.appcompat.mixin.ymadditions;

import ae2.api.networking.IGridConnection;
import github.formlessdragon.appcompat.bridge.ymadditions.YmAdditionsGuardHelper;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Non-invasive runtime safety guards for unmodified {@code ymadditions} {@code TileNetworkHub}:
 * <ol>
 *     <li>Prevents server NPE and chunk force-loading in {@code breakConnection()} when a
 *     cross-dimension receiver's world or chunk is not loaded.</li>
 *     <li>Verifies the world dimension before allowing {@code isHead} promotion in {@code onTick()},
 *     preventing a cross-dimension receiver at identical {@code (x, y, z)} from hijacking Head.</li>
 *     <li>Guards {@code onChunkUnload()} against client-side execution and unbound hubs
 *     ({@code networkUuid == null}) after {@code super.onChunkUnload()} destroys the AE node.</li>
 *     <li>Suppresses unconditional 20-tick {@code sync()} block-state broadcasts on Head hubs when
 *     {@code isConnected} has not changed.</li>
 * </ol>
 */
@Pseudo
@Mixin(targets = "com.xinyihl.ymadditions.common.title.TileNetworkHub", remap = false)
public abstract class MixinTileNetworkHub {

    @Shadow(remap = false)
    private boolean isHead;

    @Shadow(remap = false)
    private UUID networkUuid;

    @Shadow(remap = false)
    private boolean isConnected;

    @Shadow(remap = false)
    private IGridConnection connection;

    @Unique
    private Boolean appcompat$lastSyncedConnected;

    @Redirect(
        method = "breakConnection()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/World;func_175625_s(Lnet/minecraft/util/math/BlockPos;)Lnet/minecraft/tileentity/TileEntity;"
        ),
        require = 1,
        remap = false
    )
    private TileEntity appcompat$safeGetReceiverTileEntity(final World thatWorld, final BlockPos pos) {
        return YmAdditionsGuardHelper.getLoadedTileEntity(thatWorld, pos);
    }

    @Inject(
        method = "onTick()V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/xinyihl/ymadditions/common/title/TileNetworkHub;setHead(Z)V",
            shift = At.Shift.AFTER
        ),
        require = 1,
        remap = false
    )
    private void appcompat$verifyHeadDimension(final CallbackInfo ci) {
        if (!this.isHead) {
            return;
        }
        final TileEntity self = (TileEntity) (Object) this;
        if (!YmAdditionsGuardHelper.matchesNetworkHeadDimension(self.getWorld(), this.networkUuid)) {
            this.isHead = false;
        }
    }

    @Inject(
        method = "onChunkUnload()V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/xinyihl/ymadditions/common/title/base/TileMeBase;onChunkUnload()V",
            shift = At.Shift.AFTER
        ),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$guardOnChunkUnload(final CallbackInfo ci) {
        final TileEntity self = (TileEntity) (Object) this;
        if (YmAdditionsGuardHelper.shouldSkipChunkUnload(self.getWorld(), this.networkUuid)) {
            if (this.connection != null) {
                this.connection.destroy();
                this.connection = null;
            }
            ci.cancel();
        }
    }

    @Inject(
        method = "sync()V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/World;func_180501_a(Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/IBlockState;I)Z",
            shift = At.Shift.AFTER
        ),
        require = 1,
        remap = false
    )
    private void appcompat$recordSyncedConnectedState(final CallbackInfo ci) {
        this.appcompat$lastSyncedConnected = this.isConnected;
    }

    @Inject(
        method = "onTick()V",
        at = @At(
            value = "INVOKE",
            target = "Lcom/xinyihl/ymadditions/common/title/TileNetworkHub;sync()V"
        ),
        cancellable = true,
        require = 1,
        remap = false
    )
    private void appcompat$skipRedundantHeadSync(final CallbackInfo ci) {
        if (!YmAdditionsGuardHelper.shouldSyncConnectedState(this.appcompat$lastSyncedConnected, this.isConnected)) {
            ci.cancel();
        }
    }
}
