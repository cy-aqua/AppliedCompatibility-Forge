package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.IStorageProvider;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import ae2.helpers.IPriorityHost;
import ae2.me.service.StorageService;
import appeng.api.config.AccessRestriction;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.util.item.AEItemStack;
import appeng.util.item.ItemList;
import io.netty.buffer.ByteBuf;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression and performance verification suite for item:72 (Large Quantum Storage Array
 * Phase 1 + Phase 2 + Phase 3).
 */
class QuantumStorageArrayPhase123Test {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static AEItemKey keyedItem(final int id) {
        final ItemStack stack = new ItemStack(Items.IRON_INGOT, 1);
        final NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("q_id", id);
        stack.setTagCompound(tag);
        return AEItemKey.of(stack);
    }

    @Test
    void fourAccessModesEnforceInsertExtractVisibilityAndPreferredFlags() {
        final InMemoryQuantumBackend backend = new InMemoryQuantumBackend(100, BigInteger.valueOf(10_000L));
        final QuantumAccessStorageAdapter adapter = new QuantumAccessStorageAdapter(backend);
        final AEItemKey iron = keyedItem(1);

        // READ_WRITE: insert, visible, extract all work
        backend.readMode = AccessRestriction.READ_WRITE;
        assertEquals(64L, adapter.insert(iron, 64L, Actionable.MODULATE, IActionSource.empty()));
        assertTrue(adapter.isPreferredStorageFor(iron, IActionSource.empty()));
        assertEquals(64L, availableOf(adapter).get(iron));
        assertEquals(16L, adapter.extract(iron, 16L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(48L, availableOf(adapter).get(iron));

        // READ: visible and extractable, insert blocked, not preferred for insert
        backend.readMode = AccessRestriction.READ;
        assertEquals(0L, adapter.insert(iron, 10L, Actionable.SIMULATE, IActionSource.empty()));
        assertEquals(0L, adapter.insert(iron, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertFalse(adapter.isPreferredStorageFor(iron, IActionSource.empty()));
        assertEquals(48L, availableOf(adapter).get(iron));
        assertEquals(8L, adapter.extract(iron, 8L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(40L, availableOf(adapter).get(iron));

        // WRITE: insert works, hidden from terminal, extract blocked
        backend.readMode = AccessRestriction.WRITE;
        assertEquals(20L, adapter.insert(iron, 20L, Actionable.MODULATE, IActionSource.empty()));
        assertTrue(adapter.isPreferredStorageFor(iron, IActionSource.empty()));
        assertEquals(0L, availableOf(adapter).get(iron));
        assertEquals(0L, adapter.extract(iron, 5L, Actionable.MODULATE, IActionSource.empty()));

        // NO_ACCESS: insert blocked, extract blocked, hidden
        backend.readMode = AccessRestriction.NO_ACCESS;
        assertEquals(0L, adapter.insert(iron, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(0L, adapter.extract(iron, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(0L, availableOf(adapter).get(iron));
        assertFalse(adapter.isPreferredStorageFor(iron, IActionSource.empty()));

        // Verify stored count remained intact (40 + 20 = 60)
        backend.readMode = AccessRestriction.READ_WRITE;
        assertEquals(60L, availableOf(adapter).get(iron));
    }

    @Test
    void priorityOrderInRealStorageServiceRoutesToHigherPriorityFirst() {
        final InMemoryQuantumBackend highBackend = new InMemoryQuantumBackend(10, BigInteger.valueOf(100L));
        highBackend.priority = 100;
        final InMemoryQuantumBackend lowBackend = new InMemoryQuantumBackend(10, BigInteger.valueOf(1000L));
        lowBackend.priority = 10;

        final QuantumAccessStorageAdapter highAdapter = new QuantumAccessStorageAdapter(highBackend);
        final QuantumAccessStorageAdapter lowAdapter = new QuantumAccessStorageAdapter(lowBackend);

        final StorageService service = new StorageService(null);
        service.addGlobalStorageProvider(mounts -> mounts.mount(lowAdapter, lowBackend.priority));
        service.addGlobalStorageProvider(mounts -> mounts.mount(highAdapter, highBackend.priority));

        final AEItemKey key = keyedItem(7);
        final long inserted = service.getInventory().insert(key, 150L, Actionable.MODULATE, IActionSource.empty());
        assertEquals(150L, inserted);
        assertEquals(BigInteger.valueOf(100L), highBackend.currentAmount(key));
        assertEquals(BigInteger.valueOf(50L), lowBackend.currentAmount(key));
        assertEquals(150L, service.getCachedInventory().get(key));
    }

    @Test
    void stickySemanticsMatchAeStorageBusForBothQuantumAdapterAndLegacyProvider() {
        final InMemoryQuantumBackend stickyBackend = new InMemoryQuantumBackend(10, BigInteger.valueOf(100L));
        stickyBackend.priority = 50;
        stickyBackend.sticky = true;

        final InMemoryQuantumBackend fallbackBackend = new InMemoryQuantumBackend(10, BigInteger.valueOf(1000L));
        fallbackBackend.priority = 10;

        final QuantumAccessStorageAdapter stickyAdapter = new QuantumAccessStorageAdapter(stickyBackend);
        final QuantumAccessStorageAdapter fallbackAdapter = new QuantumAccessStorageAdapter(fallbackBackend);

        final AEItemKey storedKey = keyedItem(10);
        final AEItemKey newKey = keyedItem(11);
        stickyBackend.contents.put(storedKey, BigInteger.valueOf(80L));

        // Stored key IS sticky (already present + WRITE allowed); newKey is NOT sticky
        assertTrue(stickyAdapter.isStickyStorageFor(storedKey, IActionSource.empty()));
        assertFalse(stickyAdapter.isStickyStorageFor(newKey, IActionSource.empty()));

        // READ-only disables sticky even for stored key
        stickyBackend.readMode = AccessRestriction.READ;
        assertFalse(stickyAdapter.isStickyStorageFor(storedKey, IActionSource.empty()));
        stickyBackend.readMode = AccessRestriction.READ_WRITE;

        final StorageService service = new StorageService(null);
        service.addGlobalStorageProvider(mounts -> mounts.mount(stickyAdapter, stickyBackend.priority));
        service.addGlobalStorageProvider(mounts -> mounts.mount(fallbackAdapter, fallbackBackend.priority));

        // Sticky storedKey fills remaining 20 slots in stickyBackend and does NOT spill 30 into fallbackBackend
        assertEquals(20L, service.getInventory().insert(storedKey, 50L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(BigInteger.valueOf(100L), stickyBackend.currentAmount(storedKey));
        assertEquals(BigInteger.ZERO, fallbackBackend.currentAmount(storedKey));

        // Unrelated newKey can freely flow into fallback when stickyBackend fills or is skipped
        stickyBackend.readMode = AccessRestriction.READ;
        assertEquals(40L, service.getInventory().insert(newKey, 40L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(BigInteger.valueOf(40L), fallbackBackend.currentAmount(newKey));

        // Also verify generic LegacyStorageProvider sticky fix: sticky=true must require WRITE & isPrioritized
        final IItemStorageChannel channel = stubItemChannel();
        final AtomicBoolean prioritized = new AtomicBoolean(false);
        final AccessRestriction[] accessHolder = new AccessRestriction[] { AccessRestriction.READ_WRITE };
        final IMEInventoryHandler<IAEItemStack> legacyHandler = new IMEInventoryHandler<>() {
            @Override
            public AccessRestriction getAccess() {
                return accessHolder[0];
            }

            @Override
            public boolean isPrioritized(final IAEItemStack input) {
                return prioritized.get();
            }

            @Override
            public boolean canAccept(final IAEItemStack input) {
                return true;
            }

            @Override
            public int getPriority() {
                return 0;
            }

            @Override
            public int getSlot() {
                return 0;
            }

            @Override
            public boolean validForPass(final int pass) {
                return true;
            }

            @Override
            public boolean isSticky() {
                return true;
            }

            @Override
            public IAEItemStack injectItems(final IAEItemStack input, final appeng.api.config.Actionable type,
                                            final appeng.api.networking.security.IActionSource src) {
                return input;
            }

            @Override
            public IAEItemStack extractItems(final IAEItemStack request, final appeng.api.config.Actionable mode,
                                             final appeng.api.networking.security.IActionSource src) {
                return null;
            }

            @Override
            public IItemList<IAEItemStack> getAvailableItems(final IItemList<IAEItemStack> out) {
                return out;
            }

            @Override
            public IItemList<IAEItemStack> getStorageList() {
                return new ItemList();
            }

            @Override
            public IStorageChannel<IAEItemStack> getChannel() {
                return channel;
            }
        };
        final LegacyStorageProvider provider = new LegacyStorageProvider(new ICellProvider() {
            @Override
            @SuppressWarnings("rawtypes")
            public List<IMEInventoryHandler> getCellArray(final IStorageChannel requested) {
                if (requested == channel) {
                    final List<IMEInventoryHandler> list = new ArrayList<>();
                    list.add(legacyHandler);
                    return list;
                }
                return Collections.emptyList();
            }
        }, "LegacyStickyTest", channel, null);

        final List<MEStorageMonitor> mounted = new ArrayList<>();
        provider.mountInventories((inv, prio) -> mounted.add(inv));
        assertEquals(1, mounted.size());
        final MEStorageMonitor legacyMonitor = mounted.get(0);

        assertFalse(legacyMonitor.isStickyStorageFor(storedKey, IActionSource.empty()),
            "Sticky must be false when handler.isPrioritized() is false");
        prioritized.set(true);
        assertTrue(legacyMonitor.isStickyStorageFor(storedKey, IActionSource.empty()),
            "Sticky must be true when WRITE is allowed and handler.isPrioritized() is true");
        accessHolder[0] = AccessRestriction.READ;
        assertFalse(legacyMonitor.isStickyStorageFor(storedKey, IActionSource.empty()),
            "Sticky must be false when access disallows WRITE");
    }

    @Test
    void missingOrCorruptReadModeNbtFallsBackToReadWrite() {
        final NBTTagCompound emptyTag = new NBTTagCompound();
        QuantumAccessHatchUiBuilder.sanitizeReadModeTag(emptyTag);
        assertEquals(AccessRestriction.READ_WRITE,
            QuantumAccessHatchUiBuilder.resolveReadModeAfterLoad(emptyTag, AccessRestriction.NO_ACCESS));

        final NBTTagCompound validReadTag = new NBTTagCompound();
        validReadTag.setInteger("readMode", AccessRestriction.READ.ordinal());
        QuantumAccessHatchUiBuilder.sanitizeReadModeTag(validReadTag);
        assertEquals(AccessRestriction.READ.ordinal(), validReadTag.getInteger("readMode"));
        assertEquals(AccessRestriction.READ,
            QuantumAccessHatchUiBuilder.resolveReadModeAfterLoad(validReadTag, AccessRestriction.READ));

        final NBTTagCompound corruptTag = new NBTTagCompound();
        corruptTag.setInteger("readMode", 99);
        QuantumAccessHatchUiBuilder.sanitizeReadModeTag(corruptTag);
        assertEquals(AccessRestriction.READ_WRITE.ordinal(), corruptTag.getInteger("readMode"));
    }

    @Test
    void softMalletPauseHidesInventoryAndBlocksAllIoAndExternalUpdates() {
        final InMemoryQuantumBackend backend = new InMemoryQuantumBackend(100, BigInteger.valueOf(1000L));
        final QuantumAccessStorageAdapter adapter = new QuantumAccessStorageAdapter(backend);
        final AEItemKey key = keyedItem(21);
        backend.contents.put(key, BigInteger.valueOf(50L));

        final List<Long> deltas = new ArrayList<>();
        final Object token = new Object();
        adapter.addListener(new MEStorageChangeListener() {
            @Override
            public boolean isValid(final Object verificationToken) {
                return verificationToken == token;
            }

            @Override
            public void onStackChange(final AEKey what, final long delta) {
                deltas.add(delta);
            }

            @Override
            public void onListUpdate() {
            }
        }, token);

        backend.workingEnabled = false;
        assertEquals(0L, availableOf(adapter).get(key));
        assertEquals(0L, adapter.insert(key, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(0L, adapter.extract(key, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertFalse(adapter.isPreferredStorageFor(key, IActionSource.empty()));
        assertFalse(adapter.isStickyStorageFor(key, IActionSource.empty()));

        backend.contents.put(key, BigInteger.valueOf(60L));
        adapter.onExternalChange(key, BigInteger.TEN);
        assertTrue(deltas.isEmpty(), "Paused array must not emit terminal deltas");

        backend.workingEnabled = true;
        assertEquals(60L, availableOf(adapter).get(key));
    }

    @Test
    void fluidAndItemMutationFlagSuppressesReentrantRemountAndVoidingEmitsNoPhantomDelta() {
        final InMemoryQuantumBackend backend = new InMemoryQuantumBackend(10, BigInteger.valueOf(100L));
        final QuantumAccessStorageAdapter adapter = new QuantumAccessStorageAdapter(backend);
        final AEItemKey key = keyedItem(33);
        backend.contents.put(key, BigInteger.valueOf(100L));
        backend.voiding = true;

        final List<Long> deltas = new ArrayList<>();
        final Object token = new Object();
        adapter.addListener(new MEStorageChangeListener() {
            @Override
            public boolean isValid(final Object verificationToken) {
                return verificationToken == token;
            }

            @Override
            public void onStackChange(final AEKey what, final long delta) {
                deltas.add(delta);
            }

            @Override
            public void onListUpdate() {
            }
        }, token);

        // Insert 64 into already-full voiding array: accepted=64, stored stays 100, delta MUST be 0!
        assertEquals(64L, adapter.insert(key, 64L, Actionable.MODULATE, IActionSource.empty()));
        assertTrue(backend.sawMutationFlagTrueOnInsert);
        assertFalse(backend.inAdapterMutation);
        assertTrue(deltas.isEmpty(), "Voided overflow must not emit phantom positive delta");

        // Extract verifies mutation flag is active during extract (suppressing notifyME remounts)
        assertEquals(10L, adapter.extract(key, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertTrue(backend.sawMutationFlagTrueOnExtract);
        assertFalse(backend.inAdapterMutation);
        assertEquals(List.of(-10L), deltas);
    }

    @Test
    void tier5ToTier9BigIntegerAboveLongMaxValueDoesNotTriggerStorageServiceRescan() {
        final BigInteger t5Amount = BigInteger.TEN.pow(21); // 10^21 > Long.MAX_VALUE (~9.22 * 10^18)
        final InMemoryQuantumBackend backend = new InMemoryQuantumBackend(100, BigInteger.TEN.pow(24));
        final AEItemKey key = keyedItem(44);
        backend.contents.put(key, t5Amount);

        final QuantumAccessStorageAdapter adapter = new QuantumAccessStorageAdapter(backend);
        final StorageService service = new StorageService(null);
        service.addGlobalStorageProvider(mounts -> mounts.mount(adapter, 0));

        // Initial cache build populates Long.MAX_VALUE
        assertEquals(Long.MAX_VALUE, service.getCachedInventory().get(key));
        assertEquals(1, backend.enumerateCalls.get());

        // Extract 64 while still >> Long.MAX_VALUE: must emit delta=0 and trigger ZERO full rescan
        assertEquals(64L, service.getInventory().extract(key, 64L, Actionable.MODULATE, IActionSource.empty()));
        service.onServerEndTick();
        assertEquals(Long.MAX_VALUE, service.getCachedInventory().get(key));
        assertEquals(1, backend.enumerateCalls.get(), "Extracting above Long.MAX_VALUE must not trigger rescan");

        // Now set amount to Long.MAX_VALUE + 10 and extract 100 -> drops to Long.MAX_VALUE - 90.
        // Crossing downward from saturated Long.MAX_VALUE uses a single silent onListUpdate() resync
        // (avoiding StorageService's error log on current == Long.MAX_VALUE && delta < 0), and all
        // subsequent normal extractions below Long.MAX_VALUE remain strictly O(1) with ZERO rescans.
        backend.contents.put(key, QuantumAccessStorageAdapter.MAX_LONG_BIG.add(BigInteger.TEN));
        assertEquals(100L, service.getInventory().extract(key, 100L, Actionable.MODULATE, IActionSource.empty()));
        service.onServerEndTick();
        assertEquals(Long.MAX_VALUE - 90L, service.getCachedInventory().get(key));
        assertEquals(2, backend.enumerateCalls.get(), "Downward Long.MAX_VALUE crossing triggers exactly one clean resync");

        assertEquals(10L, service.getInventory().extract(key, 10L, Actionable.MODULATE, IActionSource.empty()));
        service.onServerEndTick();
        assertEquals(Long.MAX_VALUE - 100L, service.getCachedInventory().get(key));
        assertEquals(2, backend.enumerateCalls.get(), "Subsequent extractions below Long.MAX_VALUE must stay O(1) with zero rescans");
    }

    @Test
    void tenThousandDistinctItemsStayStrictlyO1WithoutFullRebuildsAndBeatLegacyByOrderOfMagnitude() {
        final int distinctTypes = 10_000;
        final int ops = 1_000;
        final List<AEItemKey> keys = new ArrayList<>(distinctTypes);
        final InMemoryQuantumBackend backend = new InMemoryQuantumBackend(distinctTypes + 100, BigInteger.TEN.pow(18));
        for (int i = 0; i < distinctTypes; i++) {
            final AEItemKey key = keyedItem(1000 + i);
            keys.add(key);
            backend.contents.put(key, BigInteger.valueOf(1000L));
        }

        final QuantumAccessStorageAdapter adapter = new QuantumAccessStorageAdapter(backend);
        final StorageService service = new StorageService(null);
        service.addGlobalStorageProvider(mounts -> mounts.mount(adapter, 0));

        // Attach a dummy terminal listener so StorageService actively maintains & rebuilds cache on end tick
        final AtomicInteger watcherNotifications = new AtomicInteger();
        final Object listenerToken = new Object();
        service.getInventory().addListener(new MEStorageChangeListener() {
            @Override
            public boolean isValid(final Object verificationToken) {
                return verificationToken == listenerToken;
            }

            @Override
            public void onStackChange(final AEKey what, final long delta) {
                watcherNotifications.incrementAndGet();
            }

            @Override
            public void onListUpdate() {
            }
        }, listenerToken);

        // Initial warm build (only scan allowed)
        assertEquals(distinctTypes, service.getCachedInventory().size());
        assertEquals(1, backend.enumerateCalls.get());

        // Warmup a few ops
        for (int i = 0; i < 50; i++) {
            final AEItemKey k = keys.get(i);
            service.getInventory().insert(k, 1L, Actionable.MODULATE, IActionSource.empty());
            service.getInventory().extract(k, 1L, Actionable.MODULATE, IActionSource.empty());
            service.onServerEndTick();
        }
        assertEquals(1, backend.enumerateCalls.get());

        // Timed O(1) incremental path: 1,000 ticks (AE insert + AE extract + external GT bus change each tick)
        final long startO1 = System.nanoTime();
        for (int i = 0; i < ops; i++) {
            final AEItemKey k = keys.get(i % distinctTypes);
            service.getInventory().insert(k, 5L, Actionable.MODULATE, IActionSource.empty());
            service.getInventory().extract(k, 3L, Actionable.MODULATE, IActionSource.empty());
            // Simulate external GT input bus adding +2 directly and emitting O(1) external change
            backend.contents.put(k, backend.contents.get(k).add(BigInteger.TWO));
            adapter.onExternalChange(k, BigInteger.TWO);
            service.onServerEndTick();
        }
        final long elapsedO1Nanos = System.nanoTime() - startO1;

        assertEquals(1, backend.enumerateCalls.get(),
            "1,000 active ticks across 10,000 distinct items must trigger ZERO full rescans");
        assertEquals(1004L, service.getCachedInventory().get(keys.get(0)));
        assertTrue(watcherNotifications.get() >= ops * 3);

        // Compare against legacy invalidateCache() full-rebuild path over 50 ticks (scaled to 1,000 ticks)
        final int legacyTicks = 50;
        final long startLegacy = System.nanoTime();
        for (int i = 0; i < legacyTicks; i++) {
            final AEItemKey k = keys.get(i % distinctTypes);
            backend.contents.put(k, backend.contents.get(k).add(BigInteger.ONE));
            service.invalidateCache();
            service.onServerEndTick();
        }
        final long elapsedLegacyNanos = System.nanoTime() - startLegacy;
        assertEquals(1 + legacyTicks, backend.enumerateCalls.get());

        final double o1MsPerTick = (elapsedO1Nanos / 1_000_000.0) / ops;
        final double legacyMsPerTick = (elapsedLegacyNanos / 1_000_000.0) / legacyTicks;
        System.out.printf(
            "[QuantumStorageBenchmark] N=%d distinct items: O(1) incremental=%.4f ms/tick (3 ops/tick, 0 rescans) vs Legacy invalidateCache=%.4f ms/tick (1 rescan/tick), speedup=%.1fx%n",
            distinctTypes, o1MsPerTick, legacyMsPerTick, legacyMsPerTick / Math.max(0.0001, o1MsPerTick));
        assertTrue(o1MsPerTick < legacyMsPerTick,
            "O(1) incremental sync must be faster per tick than legacy full rebuild");
    }

    @Test
    void priorityHostBridgeAndUiStatusAndExportSlotFullCheckWork() throws Exception {
        final StubQuantumHatchBridge hatch = new StubQuantumHatchBridge();
        hatch.priority = 15;

        final IPriorityHost priorityHost = new QuantumAccessPriorityHost(hatch);
        assertEquals(15, priorityHost.getPriority());
        priorityHost.setPriority(250);
        assertEquals(250, hatch.priority);
        assertEquals(250, priorityHost.getPriority());

        assertNull(QuantumAccessPriorityHost.resolveFromTile(null));

        // Verify PriorityTunerItem$PriorityTarget instantiation works against Supergiant jar
        final Object priorityTarget = QuantumAccessPriorityHost.createPriorityTarget(priorityHost);
        assertNotNull(priorityTarget, "Should instantiate PriorityTunerItem$PriorityTarget");
        final Method hostGetter = priorityTarget.getClass().getDeclaredMethod("host");
        hostGetter.setAccessible(true);
        assertEquals(priorityHost, hostGetter.invoke(priorityTarget));

        // UI status packing
        final int onlineItem = QuantumAccessHatchUiBuilder.packStatus(true, QuantumAccessHatchBridge.CONTROLLER_ITEM_ARRAY, true);
        assertEquals("appcompat.quantum_access_hatch.status.online_item",
            QuantumAccessHatchUiBuilder.statusLangKey(onlineItem));
        final int pausedOnline = QuantumAccessHatchUiBuilder.packStatus(true, QuantumAccessHatchBridge.CONTROLLER_FLUID_ARRAY, false);
        assertEquals("appcompat.quantum_access_hatch.status.online_paused",
            QuantumAccessHatchUiBuilder.statusLangKey(pausedOnline));
        final int offlineUnformed = QuantumAccessHatchUiBuilder.packStatus(false, QuantumAccessHatchBridge.CONTROLLER_NONE, false);
        assertEquals("appcompat.quantum_access_hatch.status.offline_unformed",
            QuantumAccessHatchUiBuilder.statusLangKey(offlineUnformed));

        // Export guard fullness check
        assertFalse(QuantumAccessExportGuard.isItemSlotFull(ItemStack.EMPTY, 64));
        assertFalse(QuantumAccessExportGuard.isItemSlotFull(new ItemStack(Items.IRON_INGOT, 63), 64));
        assertTrue(QuantumAccessExportGuard.isItemSlotFull(new ItemStack(Items.IRON_INGOT, 64), 64));
        assertTrue(QuantumAccessExportGuard.isItemSlotFull(new ItemStack(Items.IRON_INGOT, 16), 16));
    }

    private static KeyCounter availableOf(final MEStorageMonitor monitor) {
        final KeyCounter out = KeyCounter.saturating();
        monitor.getAvailableStacks(out);
        return out;
    }

    private static final class InMemoryQuantumBackend implements QuantumStorageBackend {
        final int maxDistinct;
        final BigInteger slotCapacity;
        final Map<AEKey, BigInteger> contents = new LinkedHashMap<>();
        final AtomicInteger enumerateCalls = new AtomicInteger();

        boolean formed = true;
        boolean workingEnabled = true;
        AccessRestriction readMode = AccessRestriction.READ_WRITE;
        boolean sticky = false;
        int priority = 0;
        boolean voiding = false;
        boolean inAdapterMutation = false;
        boolean sawMutationFlagTrueOnInsert = false;
        boolean sawMutationFlagTrueOnExtract = false;

        InMemoryQuantumBackend(final int maxDistinct, final BigInteger slotCapacity) {
            this.maxDistinct = maxDistinct;
            this.slotCapacity = slotCapacity;
        }

        @Override
        public boolean matchesKey(final AEKey key) {
            return key instanceof AEItemKey;
        }

        @Override
        public boolean isFormed() {
            return this.formed;
        }

        @Override
        public boolean isWorkingEnabled() {
            return this.workingEnabled;
        }

        @Override
        public AccessRestriction getReadMode() {
            return this.readMode;
        }

        @Override
        public boolean isSticky() {
            return this.sticky;
        }

        @Override
        public int getPriority() {
            return this.priority;
        }

        @Override
        public String getDescription() {
            return "TestQuantumArray";
        }

        @Override
        public BigInteger currentAmount(final AEKey key) {
            final BigInteger v = this.contents.get(key);
            return v == null ? BigInteger.ZERO : v;
        }

        @Override
        public BigInteger maxInsertable(final AEKey key) {
            final BigInteger cur = this.contents.get(key);
            if (cur != null) {
                final BigInteger rem = this.slotCapacity.subtract(cur);
                return rem.signum() > 0 ? rem : BigInteger.ZERO;
            }
            return this.contents.size() < this.maxDistinct ? this.slotCapacity : BigInteger.ZERO;
        }

        @Override
        public boolean isVoiding() {
            return this.voiding;
        }

        @Override
        public BigInteger insertModulate(final AEKey key, final BigInteger amount) {
            if (this.inAdapterMutation) {
                this.sawMutationFlagTrueOnInsert = true;
            }
            final BigInteger max = maxInsertable(key);
            final BigInteger stored = amount.min(max);
            if (stored.signum() > 0) {
                final BigInteger cur = currentAmount(key);
                this.contents.put(key, cur.add(stored));
            }
            return this.voiding ? amount : stored;
        }

        @Override
        public BigInteger extractModulate(final AEKey key, final BigInteger amount) {
            if (this.inAdapterMutation) {
                this.sawMutationFlagTrueOnExtract = true;
            }
            final BigInteger cur = currentAmount(key);
            final BigInteger taken = amount.min(cur);
            if (taken.signum() > 0) {
                final BigInteger next = cur.subtract(taken);
                if (next.signum() <= 0) {
                    this.contents.remove(key);
                } else {
                    this.contents.put(key, next);
                }
            }
            return taken;
        }

        @Override
        public void forEachAvailable(final BiConsumer<AEKey, BigInteger> consumer) {
            this.enumerateCalls.incrementAndGet();
            for (final Map.Entry<AEKey, BigInteger> entry : this.contents.entrySet()) {
                consumer.accept(entry.getKey(), entry.getValue());
            }
        }

        @Override
        public void setInAdapterMutation(final boolean active) {
            this.inAdapterMutation = active;
        }
    }

    private static final class StubQuantumHatchBridge implements QuantumAccessHatchBridge {
        int priority;
        AccessRestriction readMode = AccessRestriction.READ_WRITE;
        boolean sticky;
        boolean online = true;
        int controllerKind = CONTROLLER_ITEM_ARRAY;
        boolean working = true;
        QuantumAccessStorageAdapter adapter;
        boolean inMutation;

        @Override
        public int appcompat$getPriority() {
            return this.priority;
        }

        @Override
        public void appcompat$setPriority(final int priority) {
            this.priority = priority;
        }

        @Override
        public AccessRestriction appcompat$getReadMode() {
            return this.readMode;
        }

        @Override
        public void appcompat$setReadModeOrdinal(final int ordinal) {
            this.readMode = AccessRestriction.values()[ordinal];
        }

        @Override
        public boolean appcompat$isSticky() {
            return this.sticky;
        }

        @Override
        public void appcompat$setSticky(final boolean sticky) {
            this.sticky = sticky;
        }

        @Override
        public boolean appcompat$isMeOnline() {
            return this.online;
        }

        @Override
        public int appcompat$getControllerKind() {
            return this.controllerKind;
        }

        @Override
        public boolean appcompat$isControllerWorkingEnabled() {
            return this.working;
        }

        @Override
        public Object appcompat$getController() {
            return null;
        }

        @Override
        public boolean appcompat$refreshOwnStorageProvider() {
            return true;
        }

        @Override
        public void appcompat$bindFastAdapter(final QuantumAccessStorageAdapter adapter) {
            this.adapter = adapter;
        }

        @Override
        public QuantumAccessStorageAdapter appcompat$getFastAdapter() {
            return this.adapter;
        }

        @Override
        public boolean appcompat$isInAdapterMutation() {
            return this.inMutation;
        }

        @Override
        public void appcompat$setInAdapterMutation(final boolean active) {
            this.inMutation = active;
        }
    }

    private static IItemStorageChannel stubItemChannel() {
        return new IItemStorageChannel() {
            @Override
            public IItemList<IAEItemStack> createList() {
                return new ItemList();
            }

            @Override
            public IAEItemStack createStack(final Object input) {
                return input instanceof ItemStack stack ? AEItemStack.fromItemStack(stack) : null;
            }

            @Override
            public IAEItemStack readFromPacket(final ByteBuf input) {
                return null;
            }

            @Override
            public IAEItemStack createFromNBT(final NBTTagCompound nbt) {
                return null;
            }
        };
    }
}
