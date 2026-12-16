package appeng.block.misc;

import ae2.block.misc.TinyTNTBlock;
import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Legacy AE2 compatibility bridge for {@code appeng.block.misc.BlockTinyTNT}.
 * <p>
 * Supergiant AE2 relocated this block to {@link TinyTNTBlock}. Extending {@link TinyTNTBlock}
 * preserves binary compatibility for legacy mods or reflection lookups referencing
 * {@code appeng.block.misc.BlockTinyTNT} and its {@link #startFuse(World, BlockPos, EntityLivingBase)}
 * entry point on both client and dedicated server.
 */
public class BlockTinyTNT extends TinyTNTBlock {

    public BlockTinyTNT() {
        super(Material.TNT);
    }

    public BlockTinyTNT(final Material material) {
        super(material);
    }

    @Override
    public void startFuse(final World world, final BlockPos pos, final EntityLivingBase igniter) {
        super.startFuse(world, pos, igniter);
    }
}
