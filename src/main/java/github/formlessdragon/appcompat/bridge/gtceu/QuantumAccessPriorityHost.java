package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.container.ISubGui;
import ae2.helpers.IPriorityHost;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;

import java.lang.reflect.Constructor;

/**
 * {@link IPriorityHost} bridge exposing a {@code PartMachineQuantumAccessHatch} to Supergiant's
 * {@code PriorityTunerItem} without falsely marking unrelated {@link MetaTileEntityHolder} blocks
 * as priority hosts.
 */
public final class QuantumAccessPriorityHost implements IPriorityHost {

    private static volatile Constructor<?> priorityTargetCtor;
    private static volatile boolean priorityTargetCtorResolved;

    private final QuantumAccessHatchBridge hatch;

    public QuantumAccessPriorityHost(final QuantumAccessHatchBridge hatch) {
        this.hatch = hatch;
    }

    /**
     * Resolves an {@link IPriorityHost} if and only if {@code tile} is a {@link MetaTileEntityHolder}
     * whose active {@link MetaTileEntity} implements {@link QuantumAccessHatchBridge}.
     */
    public static IPriorityHost resolveFromTile(final TileEntity tile) {
        if (!(tile instanceof MetaTileEntityHolder holder)) {
            return null;
        }
        final MetaTileEntity mte = holder.getMetaTileEntity();
        if (mte instanceof QuantumAccessHatchBridge bridge) {
            return new QuantumAccessPriorityHost(bridge);
        }
        return null;
    }

    /**
     * Instantiates {@code PriorityTunerItem$PriorityTarget(host, null)} for {@code MixinPriorityTunerItem}.
     */
    public static Object createPriorityTarget(final IPriorityHost host) {
        if (host == null) {
            return null;
        }
        final Constructor<?> ctor = resolvePriorityTargetCtor();
        if (ctor == null) {
            return null;
        }
        try {
            return ctor.newInstance(host, null);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }

    private static Constructor<?> resolvePriorityTargetCtor() {
        if (!priorityTargetCtorResolved) {
            try {
                final Class<?> targetClass = Class.forName("ae2.items.tools.PriorityTunerItem$PriorityTarget");
                final Constructor<?> ctor = targetClass.getDeclaredConstructor(IPriorityHost.class, EnumFacing.class);
                ctor.setAccessible(true);
                priorityTargetCtor = ctor;
            } catch (ReflectiveOperationException ignored) {
                priorityTargetCtor = null;
            } finally {
                priorityTargetCtorResolved = true;
            }
        }
        return priorityTargetCtor;
    }

    @Override
    public int getPriority() {
        return this.hatch.appcompat$getPriority();
    }

    @Override
    public void setPriority(final int newValue) {
        this.hatch.appcompat$setPriority(newValue);
    }

    @Override
    public void returnToMainContainer(final EntityPlayer player, final ISubGui subGui) {
        // Quantum Access Hatch uses GTCEu's MUI2 UI; PriorityTunerItem only uses getPriority/setPriority.
    }

    @Override
    public ItemStack getMainContainerIcon() {
        if (this.hatch instanceof MetaTileEntity mte) {
            return mte.getStackForm();
        }
        return ItemStack.EMPTY;
    }
}
