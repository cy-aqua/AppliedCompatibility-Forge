package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.*;
import github.formlessdragon.appcompat.bridge.gtceu.LegacyItemSlots;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.*;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedFluidStack;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.WrappedItemStack;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.FluidStack;

final class InputBuffer {
    static final int SIZE = 16;
    final ExportOnlyAEItemSlot[] items;
    final ExportOnlyAEFluidSlot[] fluids;

    InputBuffer(ExportOnlyAEItemSlot[] items, ExportOnlyAEFluidSlot[] fluids) {
        this.items = items;
        this.fluids = fluids;
    }

    static NBTTagCompound encode(IAEStack<?> stack) {
        if (stack instanceof IAEItemStack item) {
            return LegacyItemSlots.write(item.createItemStack(), item.getStackSize());
        }
        NBTTagCompound data = new NBTTagCompound();
        if (stack instanceof IAEFluidStack fluid) fluid.getFluidStack().writeToNBT(data);
        return data;
    }

    static WrappedItemStack item(NBTTagCompound tag) {
        if (!tag.hasKey("id") || LegacyItemSlots.amount(tag) <= 0 ||
                LegacyItemSlots.amount(tag) > Integer.MAX_VALUE) return null;
        return WrappedItemStack.fromItemStack(LegacyItemSlots.read(tag));
    }

    static WrappedFluidStack fluid(NBTTagCompound tag) {
        FluidStack stack = FluidStack.loadFluidStackFromNBT(tag);
        return stack == null || stack.amount <= 0 ? null : WrappedFluidStack.fromFluidStack(stack);
    }

    NBTTagCompound write(boolean configOnly, int circuit) {
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound bus = writeSide(items, configOnly);
        bus.setByte("GhostCircuit", (byte)circuit);
        root.setTag("MEInputBus", bus);
        root.setTag("MEInputHatch", writeSide(fluids, configOnly));
        return root;
    }

    private static NBTTagCompound writeSide(ExportOnlyAESlot<?>[] slots, boolean configOnly) {
        NBTTagCompound side = new NBTTagCompound();
        NBTTagCompound config = new NBTTagCompound();
        NBTTagCompound stock = new NBTTagCompound();
        for (int i = 0; i < slots.length; i++) {
            if (slots[i].getConfig() != null) config.setTag(Integer.toString(i), encode(slots[i].getConfig()));
            if (!configOnly && slots[i].getStock() != null) stock.setTag(Integer.toString(i), encode(slots[i].getStock()));
        }
        side.setTag("ConfigStacks", config);
        if (!configOnly) side.setTag("Stock", stock);
        return side;
    }

    // A stick may contain just one legacy side. Never accept stock from a configuration paste.
    int read(NBTTagCompound root, boolean configOnly, int previousCircuit) {
        NBTTagCompound bus = root.getCompoundTag("MEInputBus");
        NBTTagCompound hatch = root.getCompoundTag("MEInputHatch");
        for (int i = 0; i < SIZE; i++) {
            String key = Integer.toString(i);
            if (!configOnly || bus.hasKey("ConfigStacks", 10))
                items[i].setConfig(item(bus.getCompoundTag("ConfigStacks").getCompoundTag(key)));
            if (!configOnly || hatch.hasKey("ConfigStacks", 10))
                fluids[i].setConfig(fluid(hatch.getCompoundTag("ConfigStacks").getCompoundTag(key)));
            if (!configOnly) {
                items[i].setStock(item(bus.getCompoundTag("Stock").getCompoundTag(key)));
                fluids[i].setStock(fluid(hatch.getCompoundTag("Stock").getCompoundTag(key)));
            }
        }
        int circuit = bus.hasKey("GhostCircuit", 99) ? bus.getInteger("GhostCircuit") : previousCircuit;
        return circuit >= -1 && circuit <= 32 ? circuit : previousCircuit;
    }

    static <T extends IAEStack<T>> void balance(ExportOnlyAESlot<T> slot, IMEMonitor<T> monitor,
                                               IActionSource source) {
        if (monitor == null) return;
        T stock = slot.getStock();
        T config = slot.getConfig();
        // WrappedItemStack.equals ignores NBT in GT #2901.
        boolean same = stock != null && config != null && (stock instanceof IAEItemStack item
            ? ItemStack.areItemsEqual(item.getDefinition(), ((IAEItemStack)config).getDefinition())
                && ItemStack.areItemStackTagsEqual(item.getDefinition(), ((IAEItemStack)config).getDefinition())
            : stock.equals(config));
        long held = stock == null ? 0 : stock.getStackSize();
        long wanted = config == null ? 0 : config.getStackSize();
        if (held > 0 && (!same || held > wanted)) {
            long excess = same ? held - wanted : held;
            T left = monitor.injectItems(stock.copy().setStackSize(excess), Actionable.MODULATE, source);
            long remaining = left == null ? 0 : left.getStackSize();
            if (remaining >= 0 && remaining < excess) {
                long next = held - (excess - remaining);
                slot.setStack(next == 0 ? null : stock.copy().setStackSize(next));
            }
            return;
        }
        if (wanted <= held || wanted > Integer.MAX_VALUE) return;
        T received = monitor.extractItems(config.copy().setStackSize(wanted - held), Actionable.MODULATE, source);
        if (received != null && received.getStackSize() > 0) slot.addStack(received);
    }
}
