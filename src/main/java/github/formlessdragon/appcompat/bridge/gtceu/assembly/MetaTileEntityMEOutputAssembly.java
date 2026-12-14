package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.*;
import appeng.fluids.util.AEFluidStack;
import appeng.util.item.AEItemStack;
import github.formlessdragon.appcompat.bridge.gtceu.SharedControllerAccess;
import gregtech.api.capability.INotifiableHandler;
import gregtech.api.gui.GuiTextures;
import gregtech.api.gui.ModularUI;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.*;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.*;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class MetaTileEntityMEOutputAssembly extends MEAssembly {
    final OutputBuffer buffer = new OutputBuffer();
    private final InaccessibleInfiniteSlot slot = new InaccessibleInfiniteSlot();
    private final InaccessibleInfiniteTank tank = new InaccessibleInfiniteTank();

    public MetaTileEntityMEOutputAssembly(ResourceLocation id) { super(id, true); }

    @Override public MetaTileEntity createMetaTileEntity(IGregTechTileEntity holder) {
        return new MetaTileEntityMEOutputAssembly(metaTileEntityId);
    }

    @Override public List<MultiblockAbility<?>> getAbilities() {
        return List.of(MultiblockAbility.EXPORT_ITEMS, MultiblockAbility.EXPORT_FLUIDS);
    }

    @Override public void registerAbilities(AbilityInstances abilities) {
        if (abilities.isKey(MultiblockAbility.EXPORT_ITEMS)) abilities.add(slot);
        if (abilities.isKey(MultiblockAbility.EXPORT_FLUIDS)) abilities.add(tank);
    }

    @Override public void addToMultiBlock(MultiblockControllerBase controller) {
        super.addToMultiBlock(controller);
        slot.addNotifiableMetaTileEntity(controller);
        tank.addNotifiableMetaTileEntity(controller);
        if (controller instanceof MultiblockWithDisplayBase display) {
            display.enableItemInfSink();
            display.enableFluidInfSink();
        }
    }

    @Override public void removeFromMultiBlock(MultiblockControllerBase controller) {
        slot.removeNotifiableMetaTileEntity(controller);
        tank.removeNotifiableMetaTileEntity(controller);
        super.removeFromMultiBlock(controller);
    }

    @Override void transfer(IMEMonitor<IAEItemStack> items, IMEMonitor<IAEFluidStack> fluids) {
        var source = getActionSource();
        OutputBuffer.flush(buffer.items, items, source, this::markDirty);
        OutputBuffer.flush(buffer.fluids, fluids, source, this::markDirty);
    }

    @Override void save(NBTTagCompound tag) { buffer.save(tag); }
    @Override void restore(NBTTagCompound tag) { buffer.restore(tag); }

    @Override protected ModularUI createUI(EntityPlayer player) {
        return ModularUI.builder(GuiTextures.BACKGROUND, AssemblyLayout.OUTPUT_WIDTH, AssemblyLayout.OUTPUT_HEIGHT)
            .widget(new AssemblyPanel(this))
            .label(8, 5, getMetaFullName(), AssemblyPanel.INK)
            .dynamicLabel(8, 15, () -> I18n.format(isOnline()
                ? "gregtech.gui.me_network.online"
                : "gregtech.gui.me_network.offline"), AssemblyPanel.INK)
            .label(8, 25, "gregtech.gui.waiting_list", AssemblyPanel.INK)
            .widget(new OutputColumn(buffer, false))
            .widget(new OutputColumn(buffer, true))
            .label(AssemblyLayout.OUTPUT_PLAYER_X, 127, "container.inventory", AssemblyPanel.INK)
            .bindPlayerInventory(player.inventory, GuiTextures.SLOT,
                AssemblyLayout.OUTPUT_PLAYER_X, AssemblyLayout.OUTPUT_PLAYER_Y)
            .build(getHolder(), player);
    }

    private abstract class Sink implements INotifiableHandler {
        private final Set<MetaTileEntity> listeners = new LinkedHashSet<>();

        @Override public void addNotifiableMetaTileEntity(MetaTileEntity mte) { listeners.add(mte); }
        @Override public void removeNotifiableMetaTileEntity(MetaTileEntity mte) { listeners.remove(mte); }

        void changed() {
            markDirty();
            Set<MetaTileEntity> targets = new LinkedHashSet<>(listeners);
            if ((Object)MetaTileEntityMEOutputAssembly.this instanceof SharedControllerAccess shared) {
                for (Object part : shared.appcompat$trackers().controllers()) {
                    if (part instanceof MetaTileEntity controller) targets.add(controller);
                }
            }
            for (MetaTileEntity target : targets) {
                if (target != null && target.isValid()) addToNotifiedList(target, this, true);
            }
        }
    }

    private final class InaccessibleInfiniteSlot extends Sink implements IItemHandlerModifiable {
        @Override public int getSlots() { return 1; }
        @Override public int getSlotLimit(int index) { return Integer.MAX_VALUE - 1; }
        @Override public ItemStack getStackInSlot(int index) { return ItemStack.EMPTY; }
        @Override public ItemStack extractItem(int index, int count, boolean simulate) { return ItemStack.EMPTY; }
        @Override public void setStackInSlot(int index, ItemStack stack) {
            if (!insertItem(index, stack, false).isEmpty()) throw new IllegalStateException("ME item overflow");
        }
        @Override public ItemStack insertItem(int index, ItemStack stack, boolean simulate) {
            if (index != 0 || stack.isEmpty()) return stack;
            if (!OutputBuffer.accept(buffer.items, AEItemStack.fromItemStack(stack), !simulate)) return stack;
            if (!simulate) changed();
            return ItemStack.EMPTY;
        }
    }

    private final class InaccessibleInfiniteTank extends Sink implements IFluidTank {
        @Override public FluidStack getFluid() { return null; }
        @Override public int getFluidAmount() { return 0; }
        @Override public int getCapacity() { return Integer.MAX_VALUE - 1; }
        @Override public FluidTankInfo getInfo() { return new FluidTankInfo(this); }
        @Override public FluidStack drain(int amount, boolean commit) { return null; }
        @Override public int fill(FluidStack stack, boolean commit) {
            if (!OutputBuffer.accept(buffer.fluids, AEFluidStack.fromFluidStack(stack), commit)) return 0;
            if (commit) changed();
            return stack.amount;
        }
    }
}
