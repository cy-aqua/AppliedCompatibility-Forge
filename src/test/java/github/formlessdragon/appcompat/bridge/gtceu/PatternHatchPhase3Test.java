package github.formlessdragon.appcompat.bridge.gtceu;

import io.netty.buffer.Unpooled;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Unit tests for Phase 3 UI backend/layout/state components:
 * <ul>
 *     <li>10-tick server throttle, digest dedup, zero-overhead when unsubscribed, and PacketBuffer roundtrip</li>
 *     <li>Dual 5x4 buffered matrix layout and >20-type downward expansion aligned to y>=201</li>
 *     <li>Mirror unbound / chunk-unloaded / missing / valid state classification &amp; fixed-size read-only fallback</li>
 *     <li>9-second through-wall highlight expiry, timer refresh, dimension-switch clear, and explicit clear</li>
 * </ul>
 */
class PatternHatchPhase3Test {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    public static final class StubSlot {
        final List<ItemStack> itemInventory = new ArrayList<>();
        final List<FluidStack> fluidInventory = new ArrayList<>();

        public List<ItemStack> getItemInventory() {
            return itemInventory;
        }

        public List<FluidStack> getFluidInventory() {
            return fluidInventory;
        }
    }

    public static final class StubHatch {
        final StubSlot[] internalInventory = new StubSlot[] { new StubSlot() };
    }

    public static final class StubUnboundMirror {
        boolean isMasterInit = false;
        int masterX = 0;
        int masterY = 0;
        int masterZ = 0;
    }

    @Test
    void bufferedSyncHandlerZeroOverheadWhenClosedAndThrottlesEveryTenTicksWithDigestDedup() {
        StubHatch hatch = new StubHatch();
        hatch.internalInventory[0].itemInventory.add(new ItemStack(Items.IRON_INGOT, 64));

        AtomicInteger supplierCalls = new AtomicInteger();
        BufferedMaterialSyncHandler handler = new BufferedMaterialSyncHandler(() -> {
            supplierCalls.incrementAndGet();
            return hatch;
        });

        // Closed / unsubscribed: zero work across 30 ticks.
        for (int t = 0; t < 30; t++) {
            Assertions.assertNull(handler.pollServerSnapshot(t == 0));
        }
        Assertions.assertEquals(0, supplierCalls.get(), "closed popup must never scan hatch");

        // Subscribe (popup opens): first tick sends initial snapshot immediately.
        handler.subscribe();
        BufferedMaterialSnapshot initial = handler.pollServerSnapshot(true);
        Assertions.assertNotNull(initial);
        Assertions.assertEquals(64L, initial.totalItemCount());
        Assertions.assertEquals(1, supplierCalls.get());

        // Ticks 1..9: throttled (no scan).
        for (int t = 1; t < BufferedMaterialSyncHandler.THROTTLE_TICKS; t++) {
            Assertions.assertNull(handler.pollServerSnapshot(false));
        }
        Assertions.assertEquals(1, supplierCalls.get());

        // Tick 10: scans once, digest unchanged -> returns null (no duplicate packet).
        Assertions.assertNull(handler.pollServerSnapshot(false));
        Assertions.assertEquals(2, supplierCalls.get());

        // Mutate buffered materials: ticks 1..9 still throttled, tick 10 pushes new snapshot.
        hatch.internalInventory[0].itemInventory.add(new ItemStack(Items.GOLD_INGOT, 16));
        for (int t = 1; t < BufferedMaterialSyncHandler.THROTTLE_TICKS; t++) {
            Assertions.assertNull(handler.pollServerSnapshot(false));
        }
        Assertions.assertEquals(2, supplierCalls.get());

        BufferedMaterialSnapshot updated = handler.pollServerSnapshot(false);
        Assertions.assertNotNull(updated);
        Assertions.assertEquals(3, supplierCalls.get());
        Assertions.assertEquals(80L, updated.totalItemCount());
        Assertions.assertEquals(2, updated.itemTypeCount());

        // Immediate refresh hook (used after refund button click) scans on the very next tick.
        hatch.internalInventory[0].itemInventory.clear();
        handler.requestImmediateRefresh();
        BufferedMaterialSnapshot afterRefund = handler.pollServerSnapshot(false);
        Assertions.assertNotNull(afterRefund);
        Assertions.assertTrue(afterRefund.isEmpty());
        Assertions.assertEquals(4, supplierCalls.get());

        // Unsubscribe (popup closes): immediately stops scanning.
        handler.unsubscribe();
        Assertions.assertFalse(handler.isSubscribed());
        for (int t = 0; t < 25; t++) {
            Assertions.assertNull(handler.pollServerSnapshot(false));
        }
        Assertions.assertEquals(4, supplierCalls.get());

        // Re-opening resends fresh snapshot immediately.
        handler.subscribe();
        Assertions.assertNotNull(handler.pollServerSnapshot(false));
        Assertions.assertEquals(5, supplierCalls.get());
    }

    @Test
    void bufferedSyncHandlerPacketBufferRoundTripPreservesCountsAndNbt() throws Exception {
        NBTTagCompound itemTag = new NBTTagCompound();
        itemTag.setString("grade", "pure");
        ItemStack tagged = new ItemStack(Items.DIAMOND, 1);
        tagged.setTagCompound(itemTag);

        NBTTagCompound fluidTag = new NBTTagCompound();
        fluidTag.setInteger("temp", 1200);

        List<BufferedMaterialSnapshot.ItemEntry> items = List.of(
            BufferedMaterialSnapshot.createItemEntry(new ItemStack(Items.IRON_INGOT, 1), 12_345L),
            BufferedMaterialSnapshot.createItemEntry(tagged, 4_500L)
        );
        List<BufferedMaterialSnapshot.FluidEntry> fluids = List.of(
            BufferedMaterialSnapshot.createFluidEntry(FluidRegistry.WATER, null, 640_000L),
            BufferedMaterialSnapshot.createFluidEntry(FluidRegistry.LAVA, fluidTag, 1_500L)
        );
        BufferedMaterialSnapshot original = BufferedMaterialSnapshot.fromEntries(items, fluids);

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        BufferedMaterialSyncHandler.writeSnapshot(buf, original);
        BufferedMaterialSnapshot decoded = BufferedMaterialSyncHandler.readSnapshot(buf);

        Assertions.assertEquals(original.computeDigest(), decoded.computeDigest());
        Assertions.assertEquals(2, decoded.itemTypeCount());
        Assertions.assertEquals(12_345L, decoded.items().get(0).amount());
        Assertions.assertEquals("pure", decoded.items().get(1).tagCopy().getString("grade"));
        Assertions.assertEquals(2, decoded.fluidTypeCount());
        Assertions.assertEquals(640_000L, decoded.fluids().get(0).amountMb());
        Assertions.assertEquals(1_500L, decoded.fluids().get(1).amountMb());
        Assertions.assertEquals(1200, decoded.fluids().get(1).tagCopy().getInteger("temp"));
    }

    @Test
    void bufferedLayoutExpandsToAlignWithPlayerInventoryBottomWhenOverTwentyTypes() {
        Assertions.assertTrue(BufferedMaterialsLayout.SCROLLBAR_WIDTH >= 5
            && BufferedMaterialsLayout.SCROLLBAR_WIDTH <= 6);
        Assertions.assertEquals(203, BufferedMaterialsLayout.POPUP_LEFT_OFFSET);

        // <= 20 items & <= 20 fluids: compact dual 5x4
        BufferedMaterialsLayout compact = BufferedMaterialsLayout.compute(17, 5);
        Assertions.assertEquals(4, compact.itemRows());
        Assertions.assertEquals(4, compact.fluidRows());
        Assertions.assertFalse(compact.isExpanded());
        Assertions.assertEquals(0, BufferedMaterialsLayout.maxScrollRow(20, compact.itemRows()));

        // > 20 items, <= 20 fluids: items expands to 5 rows, bottom aligns exactly to y=201 / panelHeight=208
        BufferedMaterialsLayout itemsOverflow = BufferedMaterialsLayout.compute(25, 3);
        Assertions.assertEquals(5, itemsOverflow.itemRows());
        Assertions.assertEquals(4, itemsOverflow.fluidRows());
        Assertions.assertTrue(itemsOverflow.isExpanded());
        Assertions.assertEquals(BufferedMaterialsLayout.MAIN_PLAYER_INV_BOTTOM_Y, itemsOverflow.contentBottomY());
        Assertions.assertEquals(BufferedMaterialsLayout.MAIN_PANEL_HEIGHT, itemsOverflow.panelHeight());
        Assertions.assertEquals(0, BufferedMaterialsLayout.maxScrollRow(25, itemsOverflow.itemRows()));
        Assertions.assertEquals(2, BufferedMaterialsLayout.maxScrollRow(35, itemsOverflow.itemRows()));

        // <= 20 items, > 20 fluids: fluids expands to 5 rows, bottom aligns exactly to y=201 / panelHeight=208
        BufferedMaterialsLayout fluidsOverflow = BufferedMaterialsLayout.compute(8, 28);
        Assertions.assertEquals(4, fluidsOverflow.itemRows());
        Assertions.assertEquals(5, fluidsOverflow.fluidRows());
        Assertions.assertEquals(BufferedMaterialsLayout.MAIN_PLAYER_INV_BOTTOM_Y, fluidsOverflow.contentBottomY());
        Assertions.assertEquals(BufferedMaterialsLayout.MAIN_PANEL_HEIGHT, fluidsOverflow.panelHeight());
        Assertions.assertEquals(1, BufferedMaterialsLayout.maxScrollRow(28, fluidsOverflow.fluidRows()));

        // Both > 20: both expand to 5 rows, bottom >= y=201
        BufferedMaterialsLayout bothOverflow = BufferedMaterialsLayout.compute(31, 26);
        Assertions.assertEquals(5, bothOverflow.itemRows());
        Assertions.assertEquals(5, bothOverflow.fluidRows());
        Assertions.assertTrue(bothOverflow.contentBottomY() >= BufferedMaterialsLayout.MAIN_PLAYER_INV_BOTTOM_Y);
        Assertions.assertEquals(2, BufferedMaterialsLayout.maxScrollRow(31, bothOverflow.itemRows()));
        Assertions.assertEquals(1, BufferedMaterialsLayout.maxScrollRow(26, bothOverflow.fluidRows()));
        Assertions.assertEquals(2, BufferedMaterialsLayout.clampScrollRow(99, 31, bothOverflow.itemRows()));
        Assertions.assertEquals(0, BufferedMaterialsLayout.clampScrollRow(-5, 31, bothOverflow.itemRows()));
    }

    @Test
    void compactItemBadgeFormattingMatchesAeStyleAndFiveCharLimit() {
        Assertions.assertEquals("0", FluidAmountFormatter.formatCompactItemBadge(0L));
        Assertions.assertEquals("64", FluidAmountFormatter.formatCompactItemBadge(64L));
        Assertions.assertEquals("512", FluidAmountFormatter.formatCompactItemBadge(512L));
        Assertions.assertEquals("999", FluidAmountFormatter.formatCompactItemBadge(999L));
        Assertions.assertEquals("1K", FluidAmountFormatter.formatCompactItemBadge(1_000L));
        Assertions.assertEquals("4.5K", FluidAmountFormatter.formatCompactItemBadge(4_500L));
        Assertions.assertEquals("12K", FluidAmountFormatter.formatCompactItemBadge(12_000L));
        Assertions.assertEquals("1.5M", FluidAmountFormatter.formatCompactItemBadge(1_500_000L));
        Assertions.assertEquals("12,345", FluidAmountFormatter.formatGroupedLong(12_345L));
    }

    @Test
    void mirrorMasterResolverClassifiesAllStatesAndFixedEmptyViewBlocksMutations() {
        Object fakeMaster = new Object();
        Assertions.assertEquals(MirrorMasterResolver.Status.UNBOUND,
            MirrorMasterResolver.classify(false, false, null, false));
        Assertions.assertEquals(MirrorMasterResolver.Status.UNBOUND,
            MirrorMasterResolver.classify(false, true, fakeMaster, true));
        Assertions.assertEquals(MirrorMasterResolver.Status.CHUNK_UNLOADED,
            MirrorMasterResolver.classify(true, false, null, false));
        Assertions.assertEquals(MirrorMasterResolver.Status.MASTER_MISSING,
            MirrorMasterResolver.classify(true, true, null, false));
        Assertions.assertEquals(MirrorMasterResolver.Status.MASTER_MISSING,
            MirrorMasterResolver.classify(true, true, fakeMaster, false));
        Assertions.assertEquals(MirrorMasterResolver.Status.VALID,
            MirrorMasterResolver.classify(true, true, fakeMaster, true));

        MirrorMasterResolver.Resolution unbound = MirrorMasterResolver.resolve(new StubUnboundMirror());
        Assertions.assertEquals(MirrorMasterResolver.Status.UNBOUND, unbound.status());
        Assertions.assertFalse(unbound.isValid());

        TextComponentTranslation errUnbound = (TextComponentTranslation) MirrorMasterResolver.buildErrorMessage(
            MirrorMasterResolver.Status.UNBOUND);
        Assertions.assertEquals(MirrorMasterResolver.LANG_UNBOUND, errUnbound.getKey());
        Assertions.assertEquals(TextFormatting.RED, errUnbound.getStyle().getColor());

        TextComponentTranslation errUnloaded = (TextComponentTranslation) MirrorMasterResolver.buildErrorMessage(
            MirrorMasterResolver.Status.CHUNK_UNLOADED);
        Assertions.assertEquals(MirrorMasterResolver.LANG_UNLOADED, errUnloaded.getKey());

        TextComponentTranslation errMissing = (TextComponentTranslation) MirrorMasterResolver.buildErrorMessage(
            MirrorMasterResolver.Status.MASTER_MISSING);
        Assertions.assertEquals(MirrorMasterResolver.LANG_MISSING, errMissing.getKey());

        ReadOnlyItemHandlerView empty36 = ReadOnlyItemHandlerView.ofOrFixedEmpty(null, 36);
        Assertions.assertEquals(36, empty36.getSlots());
        ItemStack attempt = new ItemStack(Items.IRON_INGOT, 4);
        Assertions.assertSame(attempt, empty36.insertItem(0, attempt, false));
        Assertions.assertTrue(empty36.extractItem(0, 4, false).isEmpty());
        empty36.setStackInSlot(0, attempt);
        Assertions.assertTrue(empty36.getStackInSlot(0).isEmpty());
    }

    @Test
    void highlightStateHandlesExpiryRefreshDimensionSwitchAndClear() {
        PatternMasterHighlightState state = new PatternMasterHighlightState();
        Assertions.assertFalse(state.isActive());

        // Activate for 9 seconds at t=1000 -> expires at t=10000.
        state.activate(0, -500, 6, -583, 9_000, 1_000L);
        Assertions.assertTrue(state.isActiveForDimension(0, 1_000L));
        Assertions.assertEquals(5_000L, state.remainingMs(5_000L));
        Assertions.assertEquals(-500, state.x());
        Assertions.assertEquals(6, state.y());
        Assertions.assertEquals(-583, state.z());

        // Re-click at t=6000 refreshes expiry to t=15000.
        state.activate(0, -500, 6, -583, 9_000, 6_000L);
        Assertions.assertTrue(state.isActiveForDimension(0, 12_000L));
        Assertions.assertEquals(3_000L, state.remainingMs(12_000L));

        // Expires at t=15000 and auto-clears.
        Assertions.assertFalse(state.isActiveForDimension(0, 15_000L));
        Assertions.assertFalse(state.isActive());

        // Dimension switch auto-clears highlight so returning to dim 0 does not resurrect it.
        state.activate(0, 10, 20, 30, 9_000, 20_000L);
        Assertions.assertFalse(state.isActiveForDimension(-1, 21_000L));
        Assertions.assertFalse(state.isActive());
        Assertions.assertFalse(state.isActiveForDimension(0, 21_500L));

        // Explicit clear on disconnect/unload.
        state.activate(0, 10, 20, 30, 9_000, 30_000L);
        Assertions.assertTrue(state.isActive());
        state.clear();
        Assertions.assertFalse(state.isActive());
        Assertions.assertEquals(0L, state.remainingMs(30_500L));
    }
}
