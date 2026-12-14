package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.*;
import appeng.fluids.util.AEFluidStack;
import appeng.fluids.util.MeaningfulFluidIterator;
import appeng.util.item.AEItemStack;
import gregtech.common.inventory.appeng.SerializableFluidList;
import gregtech.common.inventory.appeng.SerializableItemList;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

final class OutputBuffer {
    SerializableItemList items = new SerializableItemList();
    SerializableFluidList fluids = new TaggedFluids();

    // GT indexes only by Fluid and creates a zero-volume untagged entry. Key by SG identity
    // instead, retaining GT's serialization and the AC meaningful-record iterator.
    private static final class TaggedFluids extends SerializableFluidList {
        private final Map<IAEFluidStack, IAEFluidStack> records = new LinkedHashMap<>();

        @Override public void add(IAEFluidStack value) {
            if (value != null) records.computeIfAbsent(value, k -> k.empty()).add(value);
        }
        @Override public void addStorage(IAEFluidStack value) { add(value); }
        @Override public IAEFluidStack findPrecise(IAEFluidStack value) { return records.get(value); }
        @Override public Iterator<IAEFluidStack> iterator() {
            return new MeaningfulFluidIterator(records.values().iterator());
        }
        @Override public int size() { return records.size(); }
        @Override public void deserializeNBT(NBTTagList list) {
            records.clear();
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound data = list.getCompoundTagAt(i);
                if (data.getLong("amount") > 0) accept(this, AEFluidStack.fromNBT(data), true);
            }
        }
    }

    static <T extends IAEStack<T>> boolean accept(IItemList<T> list, T value, boolean commit) {
        if (value == null || value.getStackSize() <= 0) return false;
        T previous = list.findPrecise(value);
        if (previous != null && previous.getStackSize() > Long.MAX_VALUE - value.getStackSize()) return false;
        if (commit) list.add(value);
        return true;
    }

    static <T extends IAEStack<T>> void flush(IItemList<T> list, IMEMonitor<T> net,
                                               IActionSource source, Runnable changed) {
        if (net == null) return;
        for (T stack : list) {
            long before = stack.getStackSize();
            T remainder = net.injectItems(stack.copy(), Actionable.MODULATE, source);
            long left = remainder == null ? 0 : remainder.getStackSize();
            if (left >= 0 && left < before) {
                stack.setStackSize(left);
                changed.run();
            }
        }
    }

    void save(NBTTagCompound data) {
        data.setTag("Items", items.serializeNBT());
        data.setTag("Fluids", fluids.serializeNBT());
    }

    void restore(NBTTagCompound data) {
        items = new SerializableItemList();
        NBTTagList list = data.getTagList("Items", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound entry = list.getCompoundTagAt(i);
            if (entry.getLong("amount") > 0) accept(items, AEItemStack.fromNBT(entry), true);
        }
        fluids.deserializeNBT(data.getTagList("Fluids", 10));
    }
}
