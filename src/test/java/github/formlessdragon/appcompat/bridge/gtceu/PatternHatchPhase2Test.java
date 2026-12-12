package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.PacketHighlightPatternMaster;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.ItemStackHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Phase 2 backend foundation:
 * {@link BufferedMaterialSnapshot}, {@link FluidAmountFormatter},
 * {@link ReadOnlyItemHandlerView}, {@link PatternHatchActions},
 * {@link PacketHighlightPatternMaster}, and {@link PatternMasterHighlightClientBridge}.
 */
class PatternHatchPhase2Test {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @AfterEach
    void cleanupHighlightBridge() {
        PatternMasterHighlightClientBridge.clearListener();
    }

    private static Unsafe unsafe() throws Exception {
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return (Unsafe) f.get(null);
    }

    private static RecordingPlayer newRecordingPlayer() throws Exception {
        RecordingPlayer player = (RecordingPlayer) unsafe().allocateInstance(RecordingPlayer.class);
        player.messages = new ArrayList<>();
        return player;
    }

    private static TestProxy newTestProxy(boolean active, boolean onlineStorage) throws Exception {
        TestProxy proxy = (TestProxy) unsafe().allocateInstance(TestProxy.class);
        proxy.active = active;
        proxy.onlineStorage = onlineStorage;
        return proxy;
    }

    public static final class RecordingPlayer extends EntityPlayer {
        List<ITextComponent> messages;

        RecordingPlayer() {
            super(null, null);
        }

        @Override
        public World getEntityWorld() {
            return null;
        }

        @Override
        public void sendMessage(ITextComponent component) {
            messages.add(component);
        }

        @Override
        public boolean isSpectator() {
            return false;
        }

        @Override
        public boolean isCreative() {
            return false;
        }
    }

    public static final class TestProxy extends AENetworkProxy {
        boolean active;
        boolean onlineStorage;

        TestProxy() {
            super(null, "test", ItemStack.EMPTY, false);
        }

        @Override
        public boolean isActive() {
            return active;
        }

        @Override
        public IStorageGrid getStorage() {
            if (!onlineStorage) {
                throw GtceuStorageGridAdapter.addressUnavailable();
            }
            return (IStorageGrid) Proxy.newProxyInstance(
                IStorageGrid.class.getClassLoader(),
                new Class<?>[] { IStorageGrid.class },
                (p, m, a) -> null
            );
        }

        @Override
        public IEnergyGrid getEnergy() {
            if (!onlineStorage) {
                throw GtceuStorageGridAdapter.addressUnavailable();
            }
            return (IEnergyGrid) Proxy.newProxyInstance(
                IEnergyGrid.class.getClassLoader(),
                new Class<?>[] { IEnergyGrid.class },
                (p, m, a) -> 0.0D
            );
        }
    }

    public static class FakeRefundSlot {
        final List<ItemStack> items = new ArrayList<>();
        final List<FluidStack> fluids = new ArrayList<>();
        int refundCalls;
        Boolean lastDropOnFail;
        IActionSource lastSource;
        RefundBehavior behavior = RefundBehavior.CLEAR_ALL;

        public List<ItemStack> getItemInventory() {
            return items;
        }

        public List<FluidStack> getFluidInventory() {
            return fluids;
        }

        public void refund(AENetworkProxy proxy, IActionSource source, boolean dropOnFail) {
            refundCalls++;
            lastDropOnFail = dropOnFail;
            lastSource = source;
            switch (behavior) {
                case CLEAR_ALL -> {
                    items.clear();
                    fluids.clear();
                }
                case PARTIAL_HALF -> {
                    for (int i = 0; i < items.size(); i++) {
                        ItemStack stack = items.get(i);
                        if (stack != null && !stack.isEmpty()) {
                            int remaining = stack.getCount() / 2;
                            if (remaining <= 0) {
                                items.set(i, ItemStack.EMPTY);
                            } else {
                                ItemStack copy = stack.copy();
                                copy.setCount(remaining);
                                items.set(i, copy);
                            }
                        }
                    }
                    for (int i = 0; i < fluids.size(); i++) {
                        FluidStack fluid = fluids.get(i);
                        if (fluid != null && fluid.amount > 0) {
                            int remaining = fluid.amount / 2;
                            if (remaining <= 0) {
                                fluids.set(i, null);
                            } else {
                                FluidStack copy = fluid.copy();
                                copy.amount = remaining;
                                fluids.set(i, copy);
                            }
                        }
                    }
                }
                case THROW_GRID_OFFLINE -> throw GtceuStorageGridAdapter.addressUnavailable();
                case KEEP_ALL -> {
                    // Leave contents intact (e.g. ME storage full or offline).
                }
            }
        }
    }

    enum RefundBehavior {
        CLEAR_ALL,
        PARTIAL_HALF,
        THROW_GRID_OFFLINE,
        KEEP_ALL
    }

    public static final class FakeHatch {
        final Object[] internalInventory;
        Object proxy;
        int markDirtyCalls;

        FakeHatch(Object[] slots) {
            this.internalInventory = slots;
        }

        public Object getProxy() {
            return proxy;
        }

        public void markDirty() {
            markDirtyCalls++;
        }
    }

    private static ItemStack taggedItem(net.minecraft.item.Item item, int count, int meta, String tagKey, String tagVal) {
        ItemStack stack = new ItemStack(item, count, meta);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(tagKey, tagVal);
        stack.setTagCompound(tag);
        return stack;
    }

    private static FluidStack taggedFluid(net.minecraftforge.fluids.Fluid fluid, int amount, String tagKey, String tagVal) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(tagKey, tagVal);
        return new FluidStack(fluid, amount, tag);
    }

    @Test
    void multiSlotAggregationMergesMatchingKeysAndSortsDescendingWithStableDigest() {
        FakeRefundSlot[] slots = new FakeRefundSlot[36];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = new FakeRefundSlot();
        }

        // Empty placeholders must be ignored.
        slots[0].items.add(ItemStack.EMPTY);
        slots[0].fluids.add(new FluidStack(FluidRegistry.WATER, 0));

        // Same item + meta + NBT across multiple slots -> merged into long count (even > Integer.MAX_VALUE).
        slots[0].items.add(new ItemStack(Items.IRON_INGOT, 1_500_000_000));
        slots[5].items.add(new ItemStack(Items.IRON_INGOT, 1_500_000_000));

        // Same item, different metadata -> kept separate.
        slots[1].items.add(new ItemStack(Items.DYE, 30, 0));
        slots[2].items.add(new ItemStack(Items.DYE, 50, 4));
        slots[3].items.add(new ItemStack(Items.DYE, 25, 0)); // total meta 0 = 55 > meta 4 = 50

        // Same item + meta, different NBT -> kept separate; matching NBT merged.
        slots[4].items.add(taggedItem(Items.GOLD_INGOT, 20, 0, "grade", "A"));
        slots[6].items.add(taggedItem(Items.GOLD_INGOT, 15, 0, "grade", "A")); // total grade A = 35
        slots[7].items.add(taggedItem(Items.GOLD_INGOT, 40, 0, "grade", "B")); // total grade B = 40

        // Fluids merged by Fluid + NBT and sorted descending.
        slots[0].fluids.add(new FluidStack(FluidRegistry.WATER, 1_500));
        slots[9].fluids.add(new FluidStack(FluidRegistry.WATER, 2_500)); // water (no tag) = 4000 mB
        slots[2].fluids.add(new FluidStack(FluidRegistry.LAVA, 10_000)); // lava (no tag) = 10000 mB
        slots[3].fluids.add(taggedFluid(FluidRegistry.WATER, 144, "purity", "high"));
        slots[8].fluids.add(taggedFluid(FluidRegistry.WATER, 144, "purity", "high")); // tagged water = 288 mB

        FakeHatch hatch = new FakeHatch(slots);
        BufferedMaterialSnapshot snapshot = BufferedMaterialSnapshot.fromHatch(hatch);

        assertFalse(snapshot.isEmpty());
        assertEquals(5, snapshot.itemTypeCount());
        assertEquals(3, snapshot.fluidTypeCount());
        assertEquals(3_000_000_180L, snapshot.totalItemCount());
        assertEquals(14_288L, snapshot.totalFluidMb());

        // Items strictly descending: Iron (3B) > Dye:0 (55) > Dye:4 (50) > Gold[B] (40) > Gold[A] (35)
        List<BufferedMaterialSnapshot.ItemEntry> items = snapshot.items();
        assertEquals(Items.IRON_INGOT, items.get(0).item());
        assertEquals(3_000_000_000L, items.get(0).amount());

        assertEquals(Items.DYE, items.get(1).item());
        assertEquals(0, items.get(1).metadata());
        assertEquals(55L, items.get(1).amount());

        assertEquals(Items.DYE, items.get(2).item());
        assertEquals(4, items.get(2).metadata());
        assertEquals(50L, items.get(2).amount());

        assertEquals(Items.GOLD_INGOT, items.get(3).item());
        assertEquals("B", items.get(3).tagCopy().getString("grade"));
        assertEquals(40L, items.get(3).amount());

        assertEquals(Items.GOLD_INGOT, items.get(4).item());
        assertEquals("A", items.get(4).tagCopy().getString("grade"));
        assertEquals(35L, items.get(4).amount());

        // Fluids strictly descending: Lava (10000) > Water (4000) > Water[high] (288)
        List<BufferedMaterialSnapshot.FluidEntry> fluids = snapshot.fluids();
        assertEquals(FluidRegistry.LAVA, fluids.get(0).fluid());
        assertEquals(10_000L, fluids.get(0).amountMb());
        assertEquals("10 B (10,000 mB)", fluids.get(0).formattedAmount());

        assertEquals(FluidRegistry.WATER, fluids.get(1).fluid());
        assertNull(fluids.get(1).tagCopy());
        assertEquals(4_000L, fluids.get(1).amountMb());
        assertEquals("4 B (4,000 mB)", fluids.get(1).formattedAmount());

        assertEquals(FluidRegistry.WATER, fluids.get(2).fluid());
        assertEquals("high", fluids.get(2).tagCopy().getString("purity"));
        assertEquals(288L, fluids.get(2).amountMb());
        assertEquals("0.288 B (288 mB)", fluids.get(2).formattedAmount());

        // Sample stacks are defensive copies.
        ItemStack copy = items.get(0).sampleStack();
        copy.setCount(99);
        assertEquals(1, items.get(0).sampleStack().getCount());

        // Identical content placed in different slots yields the exact same digest.
        FakeRefundSlot[] rearranged = new FakeRefundSlot[36];
        for (int i = 0; i < rearranged.length; i++) {
            rearranged[i] = new FakeRefundSlot();
        }
        rearranged[35].items.add(new ItemStack(Items.IRON_INGOT, 1_500_000_000));
        rearranged[34].items.add(new ItemStack(Items.IRON_INGOT, 1_500_000_000));
        rearranged[33].items.add(new ItemStack(Items.DYE, 55, 0));
        rearranged[32].items.add(new ItemStack(Items.DYE, 50, 4));
        rearranged[31].items.add(taggedItem(Items.GOLD_INGOT, 40, 0, "grade", "B"));
        rearranged[30].items.add(taggedItem(Items.GOLD_INGOT, 35, 0, "grade", "A"));
        rearranged[29].fluids.add(new FluidStack(FluidRegistry.LAVA, 10_000));
        rearranged[28].fluids.add(new FluidStack(FluidRegistry.WATER, 4_000));
        rearranged[27].fluids.add(taggedFluid(FluidRegistry.WATER, 288, "purity", "high"));

        BufferedMaterialSnapshot sameSnapshot = BufferedMaterialSnapshot.fromSlots(rearranged);
        assertEquals(snapshot.computeDigest(), sameSnapshot.computeDigest());

        // Any mutation changes digest.
        rearranged[27].fluids.add(taggedFluid(FluidRegistry.WATER, 1, "purity", "high"));
        BufferedMaterialSnapshot changedSnapshot = BufferedMaterialSnapshot.fromSlots(rearranged);
        assertNotEquals(snapshot.computeDigest(), changedSnapshot.computeDigest());
    }

    @Test
    void aggregationDoesNotCapAt36DistinctMaterialTypes() {
        FakeRefundSlot[] slots = new FakeRefundSlot[36];
        for (int i = 0; i < slots.length; i++) {
            slots[i] = new FakeRefundSlot();
        }

        // Insert 50 distinct item types and 45 distinct fluid types across the 36 slots.
        long expectedItemTotal = 0L;
        for (int idx = 1; idx <= 50; idx++) {
            int slotIndex = (idx - 1) % 36;
            slots[slotIndex].items.add(taggedItem(Items.PAPER, idx * 10, 0, "variant", "item_" + idx));
            expectedItemTotal += idx * 10L;
        }
        long expectedFluidTotal = 0L;
        for (int idx = 1; idx <= 45; idx++) {
            int slotIndex = (idx - 1) % 36;
            slots[slotIndex].fluids.add(taggedFluid(FluidRegistry.WATER, idx * 144, "variant", "fluid_" + idx));
            expectedFluidTotal += idx * 144L;
        }

        BufferedMaterialSnapshot snapshot = BufferedMaterialSnapshot.fromSlots(slots);
        assertEquals(50, snapshot.itemTypeCount(), "must preserve all >36 item types without truncation");
        assertEquals(45, snapshot.fluidTypeCount(), "must preserve all >36 fluid types without truncation");
        assertEquals(95, snapshot.totalEntryCount());
        assertEquals(expectedItemTotal, snapshot.totalItemCount());
        assertEquals(expectedFluidTotal, snapshot.totalFluidMb());

        // Verify strictly descending order for both lists.
        assertEquals(500L, snapshot.items().get(0).amount());
        assertEquals(10L, snapshot.items().get(49).amount());
        for (int i = 1; i < snapshot.items().size(); i++) {
            assertTrue(snapshot.items().get(i - 1).amount() >= snapshot.items().get(i).amount());
        }

        assertEquals(45 * 144L, snapshot.fluids().get(0).amountMb());
        assertEquals(144L, snapshot.fluids().get(44).amountMb());
        for (int i = 1; i < snapshot.fluids().size(); i++) {
            assertTrue(snapshot.fluids().get(i - 1).amountMb() >= snapshot.fluids().get(i).amountMb());
        }
    }

    @Test
    void fluidAmountFormatterHandlesBoundaryValuesWithoutPrecisionLoss() {
        // Full tooltip format: exact B + comma-grouped mB.
        assertEquals("0 B (0 mB)", FluidAmountFormatter.formatBuckets(0L));
        assertEquals("0.001 B (1 mB)", FluidAmountFormatter.formatBuckets(1L));
        assertEquals("0.01 B (10 mB)", FluidAmountFormatter.formatBuckets(10L));
        assertEquals("0.016 B (16 mB)", FluidAmountFormatter.formatBuckets(16L));
        assertEquals("0.1 B (100 mB)", FluidAmountFormatter.formatBuckets(100L));
        assertEquals("0.144 B (144 mB)", FluidAmountFormatter.formatBuckets(144L));
        assertEquals("1 B (1,000 mB)", FluidAmountFormatter.formatBuckets(1_000L));
        assertEquals("1.001 B (1,001 mB)", FluidAmountFormatter.formatBuckets(1_001L));
        assertEquals("1.5 B (1,500 mB)", FluidAmountFormatter.formatBuckets(1_500L));
        assertEquals("999.999 B (999,999 mB)", FluidAmountFormatter.formatBuckets(999_999L));
        assertEquals("1,000 B (1,000,000 mB)", FluidAmountFormatter.formatBuckets(1_000_000L));
        assertEquals("1,000.144 B (1,000,144 mB)", FluidAmountFormatter.formatBuckets(1_000_144L));
        assertEquals("-1.5 B (-1,500 mB)", FluidAmountFormatter.formatBuckets(-1_500L));
        assertEquals(
            "9,223,372,036,854,775.807 B (9,223,372,036,854,775,807 mB)",
            FluidAmountFormatter.formatBuckets(Long.MAX_VALUE)
        );
        assertEquals(
            "-9,223,372,036,854,775.808 B (-9,223,372,036,854,775,808 mB)",
            FluidAmountFormatter.formatBuckets(Long.MIN_VALUE)
        );

        // Ultra-short 18x18 slot corner badge format (<= 5 chars for all non-negative values).
        long[] badgeSamples = {
            0L, 1L, 4L, 9L, 10L, 16L, 100L, 144L, 500L, 994L, 995L,
            1_000L, 1_001L, 1_250L, 1_500L, 9_994L, 9_995L,
            10_000L, 12_500L, 99_949L, 99_950L,
            100_000L, 999_499L, 999_500L,
            1_000_000L, 1_500_000L, 9_949_999L, 9_950_000L,
            10_000_000L, 999_499_999L, 999_500_000L,
            1_000_000_000L, 1_500_000_000L,
            1_000_000_000_000L, 1_000_000_000_000_000L,
            1_000_000_000_000_000_000L, Long.MAX_VALUE
        };
        for (long sample : badgeSamples) {
            String badge = FluidAmountFormatter.formatCompactBucketBadge(sample);
            assertTrue(
                badge.length() <= 5,
                () -> "Badge '" + badge + "' for " + sample + " mB exceeds 5 chars"
            );
            assertTrue(badge.endsWith("B"), () -> "Badge '" + badge + "' must use B unit");
        }
        assertEquals("0B", FluidAmountFormatter.formatCompactBucketBadge(0L));
        assertEquals(".001B", FluidAmountFormatter.formatCompactBucketBadge(1L));
        assertEquals(".009B", FluidAmountFormatter.formatCompactBucketBadge(9L));
        assertEquals("0.01B", FluidAmountFormatter.formatCompactBucketBadge(10L));
        assertEquals("0.02B", FluidAmountFormatter.formatCompactBucketBadge(16L));
        assertEquals("0.1B", FluidAmountFormatter.formatCompactBucketBadge(100L));
        assertEquals("0.14B", FluidAmountFormatter.formatCompactBucketBadge(144L));
        assertEquals("0.5B", FluidAmountFormatter.formatCompactBucketBadge(500L));
        assertEquals("0.99B", FluidAmountFormatter.formatCompactBucketBadge(994L));
        assertEquals("1B", FluidAmountFormatter.formatCompactBucketBadge(995L));
        assertEquals("1B", FluidAmountFormatter.formatCompactBucketBadge(1_000L));
        assertEquals("1.25B", FluidAmountFormatter.formatCompactBucketBadge(1_250L));
        assertEquals("1.5B", FluidAmountFormatter.formatCompactBucketBadge(1_500L));
        assertEquals("9.99B", FluidAmountFormatter.formatCompactBucketBadge(9_994L));
        assertEquals("10B", FluidAmountFormatter.formatCompactBucketBadge(9_995L));
        assertEquals("12.5B", FluidAmountFormatter.formatCompactBucketBadge(12_500L));
        assertEquals("99.9B", FluidAmountFormatter.formatCompactBucketBadge(99_949L));
        assertEquals("100B", FluidAmountFormatter.formatCompactBucketBadge(99_950L));
        assertEquals("999B", FluidAmountFormatter.formatCompactBucketBadge(999_499L));
        assertEquals("1kB", FluidAmountFormatter.formatCompactBucketBadge(999_500L));
        assertEquals("1kB", FluidAmountFormatter.formatCompactBucketBadge(1_000_000L));
        assertEquals("1.5kB", FluidAmountFormatter.formatCompactBucketBadge(1_500_000L));
        assertEquals("9.9kB", FluidAmountFormatter.formatCompactBucketBadge(9_949_999L));
        assertEquals("10kB", FluidAmountFormatter.formatCompactBucketBadge(9_950_000L));
        assertEquals("999kB", FluidAmountFormatter.formatCompactBucketBadge(999_499_999L));
        assertEquals("1MB", FluidAmountFormatter.formatCompactBucketBadge(999_500_000L));
        assertEquals("1MB", FluidAmountFormatter.formatCompactBucketBadge(1_000_000_000L));
        assertEquals("1.5MB", FluidAmountFormatter.formatCompactBucketBadge(1_500_000_000L));
        assertEquals("1GB", FluidAmountFormatter.formatCompactBucketBadge(1_000_000_000_000L));
        assertEquals("1TB", FluidAmountFormatter.formatCompactBucketBadge(1_000_000_000_000_000L));
        assertEquals("9.2PB", FluidAmountFormatter.formatCompactBucketBadge(Long.MAX_VALUE));
        assertEquals("-9.2PB", FluidAmountFormatter.formatCompactBucketBadge(Long.MIN_VALUE));

        // Compact format keeps exact precision below 1000 B and uses compact suffixes at >= 1000 B.
        assertEquals("0 B", FluidAmountFormatter.formatCompactBuckets(0L));
        assertEquals("0.001 B", FluidAmountFormatter.formatCompactBuckets(1L));
        assertEquals("0.016 B", FluidAmountFormatter.formatCompactBuckets(16L));
        assertEquals("0.144 B", FluidAmountFormatter.formatCompactBuckets(144L));
        assertEquals("1 B", FluidAmountFormatter.formatCompactBuckets(1_000L));
        assertEquals("1.5 B", FluidAmountFormatter.formatCompactBuckets(1_500L));
        assertEquals("1 kB", FluidAmountFormatter.formatCompactBuckets(1_000_000L));
        assertEquals("1.5 kB", FluidAmountFormatter.formatCompactBuckets(1_500_000L));
        assertEquals("1 MB", FluidAmountFormatter.formatCompactBuckets(1_000_000_000L));
    }

    @Test
    void refundOfflineOrMissingProxyPreservesAllBufferedMaterialsWithoutDropping() throws Exception {
        FakeRefundSlot slot0 = new FakeRefundSlot();
        slot0.items.add(new ItemStack(Items.DIAMOND, 12));
        slot0.fluids.add(new FluidStack(FluidRegistry.WATER, 1_500));

        FakeHatch hatch = new FakeHatch(new Object[] { slot0 });
        RecordingPlayer player = newRecordingPlayer();

        // Case 1: null proxy -> OFFLINE_OR_NO_PROXY, materials untouched, offline chat message sent.
        hatch.proxy = null;
        PatternHatchActions.RefundResult noProxyResult = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.OFFLINE_OR_NO_PROXY, noProxyResult.status());
        assertEquals(12L, noProxyResult.itemsAfter());
        assertEquals(1_500L, noProxyResult.fluidsAfterMb());
        assertEquals(0L, noProxyResult.itemsRefunded());
        assertEquals(0, slot0.refundCalls);
        assertEquals(12, slot0.items.get(0).getCount());
        assertEquals(1_500, slot0.fluids.get(0).amount);
        assertEquals(1, player.messages.size());
        assertEquals(PatternHatchActions.LANG_OFFLINE, ((TextComponentTranslation) player.messages.get(0)).getKey());

        // Case 2: inactive / offline proxy -> OFFLINE_OR_NO_PROXY, materials untouched.
        hatch.proxy = newTestProxy(false, false);
        PatternHatchActions.RefundResult offlineResult = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.OFFLINE_OR_NO_PROXY, offlineResult.status());
        assertEquals(12L, offlineResult.itemsAfter());
        assertEquals(1_500L, offlineResult.fluidsAfterMb());
        assertEquals(0, slot0.refundCalls);
        assertEquals(12, slot0.items.get(0).getCount());
        assertEquals(1_500, slot0.fluids.get(0).amount);
        assertEquals(2, player.messages.size());
        assertEquals(PatternHatchActions.LANG_OFFLINE, ((TextComponentTranslation) player.messages.get(1)).getKey());

        // Case 3: grid drops mid-refund (slot throws GridAccessException) -> dropOnFail=false, contents intact.
        hatch.proxy = newTestProxy(true, true);
        slot0.behavior = RefundBehavior.THROW_GRID_OFFLINE;
        PatternHatchActions.RefundResult midOfflineResult = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.OFFLINE_OR_NO_PROXY, midOfflineResult.status());
        assertEquals(1, slot0.refundCalls);
        assertEquals(Boolean.FALSE, slot0.lastDropOnFail, "must always pass dropOnFail=false");
        assertEquals(12, slot0.items.get(0).getCount());
        assertEquals(1_500, slot0.fluids.get(0).amount);
        assertEquals(3, player.messages.size());
        assertEquals(PatternHatchActions.LANG_OFFLINE, ((TextComponentTranslation) player.messages.get(2)).getKey());
    }

    @Test
    void refundDetectsGridGoingOfflineWhenSlotSwallowsGridAccessExceptionAndSupportsMirrorTarget() throws Exception {
        // Simulate real PatternSlot.refund behavior: proxy goes offline during refund,
        // PatternSlot catches GridAccessException internally and keeps all valid contents in place.
        TestProxy flappingProxy = newTestProxy(true, true);
        FakeRefundSlot flappingSlot = new FakeRefundSlot() {
            @Override
            public void refund(AENetworkProxy proxy, IActionSource source, boolean dropOnFail) {
                refundCalls++;
                lastDropOnFail = dropOnFail;
                lastSource = source;
                flappingProxy.active = false;
                flappingProxy.onlineStorage = false;
                // Swallows GridAccessException and keeps items/fluids intact (no drop).
            }
        };
        flappingSlot.items.add(new ItemStack(Items.EMERALD, 9));
        flappingSlot.fluids.add(new FluidStack(FluidRegistry.WATER, 2_000));

        FakeHatch master = new FakeHatch(new Object[] { flappingSlot });
        master.proxy = flappingProxy;
        Object mirror = new Object() {
            public Object getMaster() {
                return master;
            }
        };

        RecordingPlayer player = newRecordingPlayer();
        PatternHatchActions.RefundResult result = PatternHatchActions.refundAllToMe(mirror, player);
        assertEquals(PatternHatchActions.RefundStatus.OFFLINE_OR_NO_PROXY, result.status());
        assertEquals(1, flappingSlot.refundCalls);
        assertEquals(Boolean.FALSE, flappingSlot.lastDropOnFail);
        assertEquals(9L, result.itemsAfter());
        assertEquals(2_000L, result.fluidsAfterMb());
        assertEquals(9, flappingSlot.items.get(0).getCount());
        assertEquals(2_000, flappingSlot.fluids.get(0).amount);
        assertEquals(1, player.messages.size());
        assertEquals(PatternHatchActions.LANG_OFFLINE, ((TextComponentTranslation) player.messages.get(0)).getKey());
    }

    @Test
    void refundReportsNoMaterialAllRefundedAndPartialRemainingWithChatFeedback() throws Exception {
        FakeRefundSlot slot0 = new FakeRefundSlot();
        FakeRefundSlot slot1 = new FakeRefundSlot();
        FakeHatch hatch = new FakeHatch(new Object[] { slot0, slot1 });
        hatch.proxy = newTestProxy(true, true);
        RecordingPlayer player = newRecordingPlayer();

        // 1. Empty hatch -> NO_MATERIAL.
        slot0.items.add(ItemStack.EMPTY);
        PatternHatchActions.RefundResult emptyRes = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.NO_MATERIAL, emptyRes.status());
        assertEquals(0, slot0.refundCalls);
        assertEquals(PatternHatchActions.LANG_NO_MATERIAL, ((TextComponentTranslation) player.messages.get(0)).getKey());

        // 2. Partial refund -> PARTIAL_REMAINING.
        slot0.items.clear();
        slot0.items.add(new ItemStack(Items.IRON_INGOT, 20));
        slot1.fluids.add(new FluidStack(FluidRegistry.WATER, 1_000));
        slot0.behavior = RefundBehavior.PARTIAL_HALF;
        slot1.behavior = RefundBehavior.PARTIAL_HALF;

        PatternHatchActions.RefundResult partialRes = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.PARTIAL_REMAINING, partialRes.status());
        assertEquals(20L, partialRes.itemsBefore());
        assertEquals(10L, partialRes.itemsAfter());
        assertEquals(10L, partialRes.itemsRefunded());
        assertEquals(1_000L, partialRes.fluidsBeforeMb());
        assertEquals(500L, partialRes.fluidsAfterMb());
        assertEquals(500L, partialRes.fluidsRefundedMb());
        assertEquals(Boolean.FALSE, slot0.lastDropOnFail);
        assertEquals(Boolean.FALSE, slot1.lastDropOnFail);
        assertTrue(slot0.lastSource.player().isPresent());
        assertSame(player, slot0.lastSource.player().get());
        assertEquals(PatternHatchActions.LANG_PARTIAL_REMAINING, ((TextComponentTranslation) player.messages.get(1)).getKey());
        assertEquals("0.5 B (500 mB)", ((TextComponentTranslation) player.messages.get(1)).getFormatArgs()[1]);
        assertEquals("0.5 B (500 mB)", ((TextComponentTranslation) player.messages.get(1)).getFormatArgs()[3]);

        // 3. Full refund of remaining -> ALL_REFUNDED.
        slot0.behavior = RefundBehavior.CLEAR_ALL;
        slot1.behavior = RefundBehavior.CLEAR_ALL;

        PatternHatchActions.RefundResult fullRes = PatternHatchActions.refundAllToMe(hatch, player);
        assertEquals(PatternHatchActions.RefundStatus.ALL_REFUNDED, fullRes.status());
        assertEquals(10L, fullRes.itemsRefunded());
        assertEquals(0L, fullRes.itemsAfter());
        assertEquals(500L, fullRes.fluidsRefundedMb());
        assertEquals(0L, fullRes.fluidsAfterMb());
        assertFalse(fullRes.hasRemaining());
        assertTrue(BufferedMaterialSnapshot.fromHatch(hatch).isEmpty());
        assertEquals(PatternHatchActions.LANG_ALL_REFUNDED, ((TextComponentTranslation) player.messages.get(2)).getKey());
        assertEquals("0.5 B (500 mB)", ((TextComponentTranslation) player.messages.get(2)).getFormatArgs()[1]);
        assertTrue(hatch.markDirtyCalls >= 2);
    }

    @Test
    void readOnlyItemHandlerViewBlocksAllWriteOperationsAndProtectsBackingStacks() {
        ItemStackHandler backing = new ItemStackHandler(3);
        backing.setStackInSlot(0, new ItemStack(Items.PAPER, 16));
        backing.setStackInSlot(1, new ItemStack(Items.REDSTONE, 32));
        backing.setStackInSlot(2, ItemStack.EMPTY);

        ReadOnlyItemHandlerView view = new ReadOnlyItemHandlerView(backing);
        assertEquals(3, view.getSlots());
        assertEquals(backing.getSlotLimit(0), view.getSlotLimit(0));

        // getStackInSlot returns a copy: mutating it must not mutate backing inventory.
        ItemStack observed = view.getStackInSlot(0);
        assertEquals(Items.PAPER, observed.getItem());
        assertEquals(16, observed.getCount());
        observed.setCount(1);
        assertEquals(16, backing.getStackInSlot(0).getCount());

        // insertItem always returns input stack unchanged for both simulate=false and simulate=true.
        ItemStack toInsert = new ItemStack(Items.DIAMOND, 8);
        assertSame(toInsert, view.insertItem(2, toInsert, false));
        assertSame(toInsert, view.insertItem(2, toInsert, true));
        assertTrue(backing.getStackInSlot(2).isEmpty());

        ItemStack intoOccupied = new ItemStack(Items.PAPER, 4);
        assertSame(intoOccupied, view.insertItem(0, intoOccupied, false));
        assertEquals(16, backing.getStackInSlot(0).getCount());

        // extractItem always returns EMPTY for both simulate=false and simulate=true.
        assertTrue(view.extractItem(0, 16, false).isEmpty());
        assertTrue(view.extractItem(0, 16, true).isEmpty());
        assertEquals(16, backing.getStackInSlot(0).getCount());

        // isItemValid always returns false.
        assertFalse(view.isItemValid(0, new ItemStack(Items.PAPER)));
        assertFalse(view.isItemValid(2, new ItemStack(Items.DIAMOND)));

        // setStackInSlot is a no-op (cannot overwrite or clear existing slots or inject circuits).
        view.setStackInSlot(0, ItemStack.EMPTY);
        view.setStackInSlot(1, new ItemStack(Items.DIAMOND, 64));
        view.setStackInSlot(2, new ItemStack(Items.GOLD_INGOT, 64));
        assertEquals(Items.PAPER, backing.getStackInSlot(0).getItem());
        assertEquals(16, backing.getStackInSlot(0).getCount());
        assertEquals(Items.REDSTONE, backing.getStackInSlot(1).getItem());
        assertEquals(32, backing.getStackInSlot(1).getCount());
        assertTrue(backing.getStackInSlot(2).isEmpty());

        // ReadOnlyItemHandlerView.of(null) returns safe empty view.
        ReadOnlyItemHandlerView emptyView = ReadOnlyItemHandlerView.of(null);
        assertEquals(0, emptyView.getSlots());
        assertTrue(emptyView.getStackInSlot(0).isEmpty());
    }

    @Test
    void highlightMasterPacketSerializesEncodesViaDiscriminator3AndDispatchesToBridge() {
        NetworkHandler network = NetworkHandler.instance();
        network.initialize();

        PacketHighlightPatternMaster original = new PacketHighlightPatternMaster(-1, new BlockPos(-120, 64, 345), 9_000);
        // Verify discriminator 3 is registered on the shared SimpleNetworkWrapper.
        assertNotNull(network.channel().getPacketFrom(original));

        ByteBuf buf = Unpooled.buffer();
        try {
            original.toBytes(buf);
            PacketHighlightPatternMaster decoded = new PacketHighlightPatternMaster();
            decoded.fromBytes(buf);

            assertEquals(-1, decoded.getDimensionId());
            assertEquals(-120, decoded.getX());
            assertEquals(64, decoded.getY());
            assertEquals(345, decoded.getZ());
            assertEquals(new BlockPos(-120, 64, 345), decoded.getPos());
            assertEquals(9_000, decoded.getDurationMs());

            // Handler is safe when no client listener is attached.
            PacketHighlightPatternMaster.Handler handler = new PacketHighlightPatternMaster.Handler();
            assertNull(handler.onMessage(decoded, null));

            // Handler forwards payload to registered PatternMasterHighlightClientBridge listener.
            int[] captured = new int[5];
            PatternMasterHighlightClientBridge.setListener((dim, x, y, z, durationMs) -> {
                captured[0] = dim;
                captured[1] = x;
                captured[2] = y;
                captured[3] = z;
                captured[4] = durationMs;
            });
            assertNull(handler.onMessage(decoded, null));
            assertArrayEquals(new int[] { -1, -120, 64, 345, 9_000 }, captured);
        } finally {
            buf.release();
        }
    }
}
