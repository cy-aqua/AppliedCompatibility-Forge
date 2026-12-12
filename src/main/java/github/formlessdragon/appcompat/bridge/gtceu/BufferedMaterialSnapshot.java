package github.formlessdragon.appcompat.bridge.gtceu;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable aggregated snapshot of buffered items and fluids across all pattern slots of a
 * {@code PartMachineMECraftingPatternInputHatch}.
 * <p>
 * Items are merged by {@code (Item, metadata, NBT)} into {@code long} counts and fluids are merged
 * by {@code (Fluid, NBT)} into {@code long} mB amounts. Both lists are sorted descending by amount
 * with deterministic tie-breakers, with no 36-type cap. {@link #computeDigest()} provides a
 * lightweight 64-bit fingerprint for low-frequency diff checks.
 */
public final class BufferedMaterialSnapshot {

    private static final long FNV64_OFFSET_BASIS = 0xcbf29ce484222325L;
    private static final long FNV64_PRIME = 0x100000001b3L;

    private static final BufferedMaterialSnapshot EMPTY =
        new BufferedMaterialSnapshot(Collections.emptyList(), Collections.emptyList(), 0L, 0L);

    private static final Comparator<ItemEntry> ITEM_ORDER = (a, b) -> {
        int cmp = Long.compare(b.amount, a.amount);
        if (cmp != 0) {
            return cmp;
        }
        cmp = a.sortId.compareTo(b.sortId);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(a.metadata, b.metadata);
        if (cmp != 0) {
            return cmp;
        }
        return a.nbtSortKey.compareTo(b.nbtSortKey);
    };

    private static final Comparator<FluidEntry> FLUID_ORDER = (a, b) -> {
        int cmp = Long.compare(b.amountMb, a.amountMb);
        if (cmp != 0) {
            return cmp;
        }
        cmp = a.sortId.compareTo(b.sortId);
        if (cmp != 0) {
            return cmp;
        }
        return a.nbtSortKey.compareTo(b.nbtSortKey);
    };

    private final List<ItemEntry> items;
    private final List<FluidEntry> fluids;
    private final long totalItemCount;
    private final long totalFluidMb;
    private final long digest;

    private BufferedMaterialSnapshot(List<ItemEntry> items, List<FluidEntry> fluids,
                                     long totalItemCount, long totalFluidMb) {
        this.items = items;
        this.fluids = fluids;
        this.totalItemCount = totalItemCount;
        this.totalFluidMb = totalFluidMb;
        this.digest = calculateDigest(items, fluids);
    }

    public static BufferedMaterialSnapshot empty() {
        return EMPTY;
    }

    /**
     * Reconstructs an immutable snapshot from pre-sorted entries (e.g. after network sync).
     */
    public static BufferedMaterialSnapshot fromEntries(List<ItemEntry> itemEntries, List<FluidEntry> fluidEntries) {
        boolean noItems = itemEntries == null || itemEntries.isEmpty();
        boolean noFluids = fluidEntries == null || fluidEntries.isEmpty();
        if (noItems && noFluids) {
            return EMPTY;
        }
        List<ItemEntry> sortedItems;
        long totalItems = 0L;
        if (noItems) {
            sortedItems = Collections.emptyList();
        } else {
            List<ItemEntry> copy = new ArrayList<>(itemEntries.size());
            for (int i = 0; i < itemEntries.size(); i++) {
                ItemEntry entry = itemEntries.get(i);
                if (entry != null && entry.amount > 0L) {
                    copy.add(entry);
                    totalItems = safeAdd(totalItems, entry.amount);
                }
            }
            copy.sort(ITEM_ORDER);
            sortedItems = copy.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(copy);
        }

        List<FluidEntry> sortedFluids;
        long totalFluids = 0L;
        if (noFluids) {
            sortedFluids = Collections.emptyList();
        } else {
            List<FluidEntry> copy = new ArrayList<>(fluidEntries.size());
            for (int i = 0; i < fluidEntries.size(); i++) {
                FluidEntry entry = fluidEntries.get(i);
                if (entry != null && entry.amountMb > 0L) {
                    copy.add(entry);
                    totalFluids = safeAdd(totalFluids, entry.amountMb);
                }
            }
            copy.sort(FLUID_ORDER);
            sortedFluids = copy.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(copy);
        }

        if (sortedItems.isEmpty() && sortedFluids.isEmpty()) {
            return EMPTY;
        }
        return new BufferedMaterialSnapshot(sortedItems, sortedFluids, totalItems, totalFluids);
    }

    /** Creates an {@link ItemEntry} from a prototype stack and exact positive amount. */
    public static ItemEntry createItemEntry(ItemStack prototype, long amount) {
        if (prototype == null || prototype.isEmpty() || amount <= 0L) {
            return null;
        }
        ItemStack copy = prototype.copy();
        copy.setCount(1);
        NBTTagCompound tag = copy.getTagCompound();
        return new ItemEntry(copy, copy.getMetadata(), tag == null ? null : tag.copy(), amount);
    }

    /** Creates a {@link FluidEntry} from a fluid, optional NBT tag, and exact positive mB amount. */
    public static FluidEntry createFluidEntry(Fluid fluid, NBTTagCompound tag, long amountMb) {
        if (fluid == null || amountMb <= 0L) {
            return null;
        }
        NBTTagCompound tagCopy = tag == null ? null : tag.copy();
        FluidStack proto = new FluidStack(fluid, 1, tagCopy == null ? null : tagCopy.copy());
        return new FluidEntry(proto, tagCopy, amountMb);
    }

    /** Aggregates all non-empty items and fluids held in {@code hatch}'s {@code internalInventory}. */
    public static BufferedMaterialSnapshot fromHatch(Object hatch) {
        return fromSlots(PatternSlotInspector.slotsOf(hatch));
    }

    /** Aggregates all non-empty items and fluids held across the given pattern slots array. */
    public static BufferedMaterialSnapshot fromSlots(Object[] slots) {
        if (slots == null || slots.length == 0) {
            return EMPTY;
        }

        Map<ItemKey, ItemAccumulator> itemTotals = new LinkedHashMap<>();
        Map<FluidKey, FluidAccumulator> fluidTotals = new LinkedHashMap<>();
        long totalItems = 0L;
        long totalFluids = 0L;

        for (Object slot : slots) {
            if (slot == null) {
                continue;
            }
            List<?> itemList = readSlotList(slot, "getItemInventory", "itemInventory");
            if (itemList != null) {
                for (Object raw : itemList) {
                    if (!(raw instanceof ItemStack stack) || stack.isEmpty()) {
                        continue;
                    }
                    int count = stack.getCount();
                    if (count <= 0) {
                        continue;
                    }
                    Item item = stack.getItem();
                    int meta = stack.getMetadata();
                    NBTTagCompound tag = stack.getTagCompound();
                    ItemKey key = new ItemKey(item, meta, tag == null ? null : tag.copy());
                    ItemAccumulator acc = itemTotals.get(key);
                    if (acc == null) {
                        ItemStack proto = stack.copy();
                        proto.setCount(1);
                        acc = new ItemAccumulator(proto, meta, key.tag, 0L);
                        itemTotals.put(key, acc);
                    }
                    acc.amount = safeAdd(acc.amount, count);
                    totalItems = safeAdd(totalItems, count);
                }
            }

            List<?> fluidList = readSlotList(slot, "getFluidInventory", "fluidInventory");
            if (fluidList != null) {
                for (Object raw : fluidList) {
                    if (!(raw instanceof FluidStack stack) || stack.getFluid() == null || stack.amount <= 0) {
                        continue;
                    }
                    Fluid fluid = stack.getFluid();
                    NBTTagCompound tag = stack.tag;
                    FluidKey key = new FluidKey(fluid, tag == null ? null : tag.copy());
                    FluidAccumulator acc = fluidTotals.get(key);
                    if (acc == null) {
                        FluidStack proto = new FluidStack(fluid, 1, key.tag == null ? null : key.tag.copy());
                        acc = new FluidAccumulator(proto, key.tag, 0L);
                        fluidTotals.put(key, acc);
                    }
                    acc.amountMb = safeAdd(acc.amountMb, stack.amount);
                    totalFluids = safeAdd(totalFluids, stack.amount);
                }
            }
        }

        if (itemTotals.isEmpty() && fluidTotals.isEmpty()) {
            return EMPTY;
        }

        List<ItemEntry> sortedItems;
        if (itemTotals.isEmpty()) {
            sortedItems = Collections.emptyList();
        } else {
            List<ItemEntry> list = new ArrayList<>(itemTotals.size());
            for (ItemAccumulator acc : itemTotals.values()) {
                list.add(new ItemEntry(acc.prototype, acc.metadata, acc.tag, acc.amount));
            }
            list.sort(ITEM_ORDER);
            sortedItems = Collections.unmodifiableList(list);
        }

        List<FluidEntry> sortedFluids;
        if (fluidTotals.isEmpty()) {
            sortedFluids = Collections.emptyList();
        } else {
            List<FluidEntry> list = new ArrayList<>(fluidTotals.size());
            for (FluidAccumulator acc : fluidTotals.values()) {
                list.add(new FluidEntry(acc.prototype, acc.tag, acc.amountMb));
            }
            list.sort(FLUID_ORDER);
            sortedFluids = Collections.unmodifiableList(list);
        }

        return new BufferedMaterialSnapshot(sortedItems, sortedFluids, totalItems, totalFluids);
    }

    public List<ItemEntry> items() {
        return items;
    }

    public List<FluidEntry> fluids() {
        return fluids;
    }

    public boolean isEmpty() {
        return items.isEmpty() && fluids.isEmpty();
    }

    public long totalItemCount() {
        return totalItemCount;
    }

    public long totalFluidMb() {
        return totalFluidMb;
    }

    public int itemTypeCount() {
        return items.size();
    }

    public int fluidTypeCount() {
        return fluids.size();
    }

    public int totalEntryCount() {
        return items.size() + fluids.size();
    }

    /**
     * Returns a lightweight 64-bit FNV-1a fingerprint over the sorted item and fluid entries
     * (identity, metadata, NBT, and exact long amounts) for low-frequency change detection.
     */
    public long computeDigest() {
        return digest;
    }

    private static long calculateDigest(List<ItemEntry> items, List<FluidEntry> fluids) {
        long h = FNV64_OFFSET_BASIS;
        h = mixInt(h, items.size());
        h = mixInt(h, fluids.size());
        for (int i = 0; i < items.size(); i++) {
            ItemEntry entry = items.get(i);
            h = mixByte(h, 1);
            h = mixString(h, entry.sortId);
            h = mixInt(h, entry.metadata);
            h = mixString(h, entry.nbtSortKey);
            h = mixLong(h, entry.amount);
        }
        for (int i = 0; i < fluids.size(); i++) {
            FluidEntry entry = fluids.get(i);
            h = mixByte(h, 2);
            h = mixString(h, entry.sortId);
            h = mixString(h, entry.nbtSortKey);
            h = mixLong(h, entry.amountMb);
        }
        return h;
    }

    private static long mixByte(long h, int value) {
        return (h ^ (value & 0xFFL)) * FNV64_PRIME;
    }

    private static long mixInt(long h, int value) {
        h = mixByte(h, value);
        h = mixByte(h, value >>> 8);
        h = mixByte(h, value >>> 16);
        h = mixByte(h, value >>> 24);
        return h;
    }

    private static long mixLong(long h, long value) {
        for (int shift = 0; shift < 64; shift += 8) {
            h = mixByte(h, (int) (value >>> shift));
        }
        return h;
    }

    private static long mixString(long h, String value) {
        int len = value.length();
        h = mixInt(h, len);
        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            h = mixByte(h, c & 0xFF);
            h = mixByte(h, (c >>> 8) & 0xFF);
        }
        return h;
    }

    private static long safeAdd(long a, long b) {
        if (b > 0L && a > Long.MAX_VALUE - b) {
            return Long.MAX_VALUE;
        }
        return a + b;
    }

    private static List<?> readSlotList(Object slot, String getterName, String fieldName) {
        try {
            Object value = slot.getClass().getMethod(getterName).invoke(slot);
            if (value instanceof List<?> list) {
                return list;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Fall back to declared field lookup for minimal test stubs.
        }
        for (Class<?> type = slot.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                Object value = field.get(slot);
                return value instanceof List<?> list ? list : null;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep walking up the class hierarchy.
            }
        }
        return null;
    }

    private static String itemSortId(Item item) {
        ResourceLocation registryName = item.getRegistryName();
        if (registryName != null) {
            return registryName.toString();
        }
        String key = item.getTranslationKey();
        return key != null ? key : item.getClass().getName();
    }

    private static String fluidSortId(Fluid fluid) {
        String name = fluid.getName();
        return name != null ? name : fluid.getClass().getName();
    }

    private static String nbtSortKey(NBTTagCompound tag) {
        return tag == null ? "" : tag.toString();
    }

    public static final class ItemEntry {
        private final ItemStack prototype;
        private final int metadata;
        private final NBTTagCompound tag;
        private final long amount;
        private final String sortId;
        private final String nbtSortKey;

        ItemEntry(ItemStack prototype, int metadata, NBTTagCompound tag, long amount) {
            this.prototype = prototype;
            this.metadata = metadata;
            this.tag = tag;
            this.amount = amount;
            this.sortId = itemSortId(prototype.getItem());
            this.nbtSortKey = nbtSortKey(tag);
        }

        /** Returns a defensive copy of a count-1 representative stack with the entry's item, meta, and NBT. */
        public ItemStack sampleStack() {
            return prototype.copy();
        }

        public Item item() {
            return prototype.getItem();
        }

        public int metadata() {
            return metadata;
        }

        public NBTTagCompound tagCopy() {
            return tag == null ? null : tag.copy();
        }

        public long amount() {
            return amount;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ItemEntry other)) {
                return false;
            }
            return amount == other.amount
                && metadata == other.metadata
                && prototype.getItem() == other.prototype.getItem()
                && Objects.equals(tag, other.tag);
        }

        @Override
        public int hashCode() {
            return Objects.hash(prototype.getItem(), metadata, tag, amount);
        }

        @Override
        public String toString() {
            return sortId + ":" + metadata + " x" + amount;
        }
    }

    public static final class FluidEntry {
        private final FluidStack prototype;
        private final NBTTagCompound tag;
        private final long amountMb;
        private final String sortId;
        private final String nbtSortKey;

        FluidEntry(FluidStack prototype, NBTTagCompound tag, long amountMb) {
            this.prototype = prototype;
            this.tag = tag;
            this.amountMb = amountMb;
            this.sortId = fluidSortId(prototype.getFluid());
            this.nbtSortKey = nbtSortKey(tag);
        }

        /** Returns a defensive copy of a 1 mB representative fluid stack with the entry's fluid and NBT. */
        public FluidStack sampleStack() {
            return prototype.copy();
        }

        public Fluid fluid() {
            return prototype.getFluid();
        }

        public NBTTagCompound tagCopy() {
            return tag == null ? null : tag.copy();
        }

        public long amountMb() {
            return amountMb;
        }

        public String formattedAmount() {
            return FluidAmountFormatter.formatBuckets(amountMb);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof FluidEntry other)) {
                return false;
            }
            return amountMb == other.amountMb
                && Objects.equals(prototype.getFluid(), other.prototype.getFluid())
                && Objects.equals(tag, other.tag);
        }

        @Override
        public int hashCode() {
            return Objects.hash(prototype.getFluid(), tag, amountMb);
        }

        @Override
        public String toString() {
            return sortId + " " + formattedAmount();
        }
    }

    private static final class ItemKey {
        final Item item;
        final int metadata;
        final NBTTagCompound tag;
        final int hash;

        ItemKey(Item item, int metadata, NBTTagCompound tag) {
            this.item = item;
            this.metadata = metadata;
            this.tag = tag;
            this.hash = Objects.hash(item, metadata, tag);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ItemKey other)) {
                return false;
            }
            return item == other.item && metadata == other.metadata && Objects.equals(tag, other.tag);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final class FluidKey {
        final Fluid fluid;
        final NBTTagCompound tag;
        final int hash;

        FluidKey(Fluid fluid, NBTTagCompound tag) {
            this.fluid = fluid;
            this.tag = tag;
            this.hash = Objects.hash(fluid, tag);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof FluidKey other)) {
                return false;
            }
            return Objects.equals(fluid, other.fluid) && Objects.equals(tag, other.tag);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final class ItemAccumulator {
        final ItemStack prototype;
        final int metadata;
        final NBTTagCompound tag;
        long amount;

        ItemAccumulator(ItemStack prototype, int metadata, NBTTagCompound tag, long amount) {
            this.prototype = prototype;
            this.metadata = metadata;
            this.tag = tag;
            this.amount = amount;
        }
    }

    private static final class FluidAccumulator {
        final FluidStack prototype;
        final NBTTagCompound tag;
        long amountMb;

        FluidAccumulator(FluidStack prototype, NBTTagCompound tag, long amountMb) {
            this.prototype = prototype;
            this.tag = tag;
            this.amountMb = amountMb;
        }
    }
}
