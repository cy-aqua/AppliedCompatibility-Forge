package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.config.Actionable;
import ae2.api.networking.IGrid;
import ae2.api.networking.IGridNode;
import ae2.api.networking.security.IActionSource;
import ae2.api.networking.storage.IStorageService;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.IStorageMounts;
import ae2.api.storage.IStorageProvider;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import appeng.api.config.AccessRestriction;
import appeng.api.networking.IGridHost;
import appeng.api.networking.events.MENetworkCellArrayUpdate;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.parts.IPart;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import appeng.api.util.AEPartLocation;
import appeng.api.util.IReadOnlyCollection;
import appeng.util.item.AEItemStack;
import appeng.util.item.ItemList;
import io.netty.buffer.ByteBuf;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageGridAlterationAndCellBridgeTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    @Test
    void postAlterationOfStoredItemsInvalidatesStorageCacheWhenNonEmpty() {
        final AtomicInteger invalidations = new AtomicInteger();
        final IStorageService storageService = stubStorageService(invalidations, new ArrayList<>());
        final IStorageGrid grid = new GtceuStorageGridAdapter(storageService, null);
        final IItemStorageChannel channel = stubItemChannel();
        final IAEItemStack change = AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, 4));

        grid.postAlterationOfStoredItems(channel, Collections.singletonList(change),
            appeng.api.networking.security.IActionSource.empty());
        assertEquals(1, invalidations.get());

        // Empty or null inputs must not trigger spurious cache invalidations
        grid.postAlterationOfStoredItems(channel, Collections.emptyList(),
            appeng.api.networking.security.IActionSource.empty());
        grid.postAlterationOfStoredItems(channel, null,
            appeng.api.networking.security.IActionSource.empty());
        assertEquals(1, invalidations.get());
    }

    @Test
    void offlineStorageGridPostAlterationNoOpsSafely() {
        final IItemStorageChannel channel = stubItemChannel();
        final IAEItemStack change = AEItemStack.fromItemStack(new ItemStack(Items.GOLD_INGOT, 1));
        GtceuStorageGridAdapter.offline().postAlterationOfStoredItems(channel, Collections.singletonList(change),
            appeng.api.networking.security.IActionSource.empty());
    }

    @Test
    void gridAdapterExposesNodesAndCellArrayUpdateRefreshesLegacyStorageProviders() {
        final AtomicInteger invalidations = new AtomicInteger();
        final List<IGridNode> refreshedNodes = new ArrayList<>();
        final IStorageService storageService = stubStorageService(invalidations, refreshedNodes);

        final LegacyStorageProvider legacyProvider = new LegacyStorageProvider(new ICellProvider() {}, "QuantumHatch");
        final IGridNode legacyNode = stubGridNode(new Object(), legacyProvider, true);
        final IGridNode nativeNode = stubGridNode(new Object(), null, true);
        final List<IGridNode> gridNodes = new ArrayList<>();
        gridNodes.add(legacyNode);
        gridNodes.add(nativeNode);

        final IGrid newGrid = stubGrid(storageService, gridNodes);
        final GtceuGridAdapter adapter = new GtceuGridAdapter(newGrid);

        final IReadOnlyCollection<appeng.api.networking.IGridNode> nodes = adapter.getNodes();
        assertEquals(2, nodes.size());
        assertFalse(nodes.isEmpty());
        for (final appeng.api.networking.IGridNode node : nodes) {
            assertTrue(node.isActive());
            final IGridHost machine = node.getMachine();
            assertNotNull(machine, "getMachine() must never return null (Kotlin checkNotNull compatibility)");
        }

        adapter.postEvent(new MENetworkCellArrayUpdate());
        assertEquals(1, refreshedNodes.size());
        assertEquals(legacyNode, refreshedNodes.get(0));
        assertEquals(1, invalidations.get());
    }

    @Test
    void legacyStorageProviderMountsAndBridgesQuantumStyleCellHandler() {
        final IItemStorageChannel channel = stubItemChannel();
        final StubItemCellHandler cellHandler = new StubItemCellHandler(channel, 42, true);
        final ICellProvider cellProvider = new ICellProvider() {
            @Override
            @SuppressWarnings("rawtypes")
            public List<IMEInventoryHandler> getCellArray(final IStorageChannel requested) {
                if (requested == channel) {
                    final List<IMEInventoryHandler> list = new ArrayList<>();
                    list.add(cellHandler);
                    return list;
                }
                return Collections.emptyList();
            }

            @Override
            public int getPriority() {
                return 42;
            }
        };

        final List<MEStorageMonitor> mountedStorages = new ArrayList<>();
        final List<Integer> mountedPriorities = new ArrayList<>();
        final IStorageMounts mounts = (storage, priority) -> {
            mountedStorages.add(storage);
            mountedPriorities.add(priority);
        };

        final LegacyStorageProvider provider = new LegacyStorageProvider(cellProvider, "QuantumAccessHatch", channel, null);
        provider.mountInventories(mounts);

        assertEquals(1, mountedStorages.size());
        assertEquals(42, mountedPriorities.get(0));

        final MEStorageMonitor storage = mountedStorages.get(0);
        final List<Long> observedDeltas = new ArrayList<>();
        final Object token = new Object();
        storage.addListener(new MEStorageChangeListener() {
            @Override
            public boolean isValid(final Object verificationToken) {
                return verificationToken == token;
            }

            @Override
            public void onStackChange(final AEKey what, final long delta) {
                observedDeltas.add(delta);
            }

            @Override
            public void onListUpdate() {
            }
        }, token);
        final AEItemKey ironKey = AEItemKey.of(new ItemStack(Items.IRON_INGOT, 1));
        assertTrue(storage.isStickyStorageFor(ironKey, IActionSource.empty()));
        assertTrue(storage.isPreferredStorageFor(ironKey, IActionSource.empty()));

        assertEquals(10L, storage.insert(ironKey, 10L, Actionable.SIMULATE, IActionSource.empty()));
        assertEquals(0L, cellHandler.storedCount);
        assertTrue(observedDeltas.isEmpty());

        assertEquals(10L, storage.insert(ironKey, 10L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(10L, cellHandler.storedCount);
        assertEquals(List.of(10L), observedDeltas);

        final KeyCounter available = new KeyCounter();
        storage.getAvailableStacks(available);
        assertEquals(10L, available.get(ironKey));

        assertEquals(4L, storage.extract(ironKey, 4L, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(6L, cellHandler.storedCount);
        assertEquals(List.of(10L, -4L), observedDeltas);
    }

    @Test
    void partLocationOppositeAndPartExternalNodeAbiWork() {
        assertEquals(AEPartLocation.DOWN, AEPartLocation.UP.getOpposite());
        assertEquals(AEPartLocation.NORTH, AEPartLocation.SOUTH.getOpposite());
        assertEquals(AEPartLocation.WEST, AEPartLocation.EAST.getOpposite());
        assertEquals(AEPartLocation.INTERNAL, AEPartLocation.INTERNAL.getOpposite());

        final IPart part = new IPart() {};
        assertNull(part.getExternalFacingNode());
    }

    private static IStorageService stubStorageService(final AtomicInteger invalidations,
                                                      final List<IGridNode> refreshedNodes) {
        return (IStorageService) Proxy.newProxyInstance(
            IStorageService.class.getClassLoader(),
            new Class<?>[] { IStorageService.class },
            (proxy, method, args) -> {
                if ("invalidateCache".equals(method.getName())) {
                    invalidations.incrementAndGet();
                    return null;
                }
                if ("refreshNodeStorageProvider".equals(method.getName()) && args != null && args.length == 1) {
                    refreshedNodes.add((IGridNode) args[0]);
                    return null;
                }
                return null;
            });
    }

    private static IGridNode stubGridNode(final Object owner,
                                          final IStorageProvider storageProvider,
                                          final boolean active) {
        return (IGridNode) Proxy.newProxyInstance(
            IGridNode.class.getClassLoader(),
            new Class<?>[] { IGridNode.class },
            (proxy, method, args) -> {
                if ("equals".equals(method.getName())) {
                    return proxy == args[0];
                }
                if ("hashCode".equals(method.getName())) {
                    return System.identityHashCode(proxy);
                }
                if ("getOwner".equals(method.getName())) {
                    return owner;
                }
                if ("isActive".equals(method.getName())) {
                    return active;
                }
                if ("isPowered".equals(method.getName())) {
                    return active;
                }
                if ("getService".equals(method.getName()) && args != null && args.length == 1) {
                    return args[0] == IStorageProvider.class ? storageProvider : null;
                }
                return null;
            });
    }

    private static IGrid stubGrid(final IStorageService storageService, final List<IGridNode> nodes) {
        return (IGrid) Proxy.newProxyInstance(
            IGrid.class.getClassLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> {
                if ("getStorageService".equals(method.getName())) {
                    return storageService;
                }
                if ("getNodes".equals(method.getName())) {
                    return nodes;
                }
                return null;
            });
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
            public IAEItemStack createFromNBT(final NBTTagCompound nbt) {
                return null;
            }

            @Override
            public IAEItemStack readFromPacket(final ByteBuf input) {
                return null;
            }
        };
    }

    private static final class StubItemCellHandler implements IMEInventoryHandler<IAEItemStack> {
        private final IItemStorageChannel channel;
        private final int priority;
        private final boolean sticky;
        long storedCount;

        private StubItemCellHandler(final IItemStorageChannel channel, final int priority, final boolean sticky) {
            this.channel = channel;
            this.priority = priority;
            this.sticky = sticky;
        }

        @Override
        public IAEItemStack injectItems(final IAEItemStack input,
                                        final appeng.api.config.Actionable mode,
                                        final appeng.api.networking.security.IActionSource source) {
            if (mode == appeng.api.config.Actionable.MODULATE) {
                this.storedCount += input.getStackSize();
            }
            return null;
        }

        @Override
        public IAEItemStack extractItems(final IAEItemStack request,
                                         final appeng.api.config.Actionable mode,
                                         final appeng.api.networking.security.IActionSource source) {
            final long toExtract = Math.min(this.storedCount, request.getStackSize());
            if (toExtract <= 0L) {
                return null;
            }
            if (mode == appeng.api.config.Actionable.MODULATE) {
                this.storedCount -= toExtract;
            }
            final IAEItemStack out = request.copy();
            out.setStackSize(toExtract);
            return out;
        }

        @Override
        public IItemList<IAEItemStack> getStorageList() {
            return getAvailableItems(new ItemList());
        }

        @Override
        public IItemList<IAEItemStack> getAvailableItems(final IItemList<IAEItemStack> out) {
            if (this.storedCount > 0L) {
                final IAEItemStack stack = AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, 1));
                stack.setStackSize(this.storedCount);
                out.addStorage(stack);
            }
            return out;
        }

        @Override
        public IStorageChannel<IAEItemStack> getChannel() {
            return this.channel;
        }

        @Override
        public AccessRestriction getAccess() {
            return AccessRestriction.READ_WRITE;
        }

        @Override
        public boolean isPrioritized(final IAEItemStack input) {
            return true;
        }

        @Override
        public boolean canAccept(final IAEItemStack input) {
            return true;
        }

        @Override
        public int getPriority() {
            return this.priority;
        }

        @Override
        public int getSlot() {
            return 0;
        }

        @Override
        public boolean validForPass(final int i) {
            return true;
        }

        @Override
        public boolean isSticky() {
            return this.sticky;
        }
    }
}
