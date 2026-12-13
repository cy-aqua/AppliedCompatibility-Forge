package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.config.Actionable;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEKey;
import ae2.api.stacks.KeyCounter;
import ae2.api.storage.IStorageMounts;
import ae2.api.storage.IStorageProvider;
import ae2.api.storage.MEStorage;
import ae2.api.storage.MEStorageChangeListener;
import ae2.api.storage.MEStorageMonitor;
import appeng.api.AEApi;
import appeng.api.config.AccessRestriction;
import appeng.api.storage.ICellProvider;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.IStorageChannel;
import appeng.api.storage.channels.IFluidStorageChannel;
import appeng.api.storage.channels.IItemStorageChannel;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import github.formlessdragon.appcompat.bridge.ae.LegacyAeStorageBridge;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Bridges legacy {@link ICellProvider} / {@link appeng.api.storage.ICellContainer} machines
 * (such as GTLiteCore's Quantum Access Hatch) into Supergiant's {@link IStorageProvider}.
 */
public final class LegacyStorageProvider implements IStorageProvider {

    private final ICellProvider provider;
    private final String description;
    private final boolean useExplicitChannels;
    private final IItemStorageChannel explicitItemChannel;
    private final IFluidStorageChannel explicitFluidChannel;

    public LegacyStorageProvider(final ICellProvider provider, final String description) {
        this.provider = provider;
        this.description = description == null || description.isEmpty() ? "Legacy ME Storage" : description;
        this.useExplicitChannels = false;
        this.explicitItemChannel = null;
        this.explicitFluidChannel = null;
    }

    LegacyStorageProvider(final ICellProvider provider,
                          final String description,
                          final IItemStorageChannel itemChannel,
                          final IFluidStorageChannel fluidChannel) {
        this.provider = provider;
        this.description = description == null || description.isEmpty() ? "Legacy ME Storage" : description;
        this.useExplicitChannels = true;
        this.explicitItemChannel = itemChannel;
        this.explicitFluidChannel = fluidChannel;
    }

    @Override
    public void mountInventories(final IStorageMounts storageMounts) {
        if (storageMounts == null || this.provider == null) {
            return;
        }
        if (this.provider instanceof QuantumAccessHatchBridge quantumHatch) {
            if (quantumHatch.appcompat$getControllerKind() == QuantumAccessHatchBridge.CONTROLLER_NONE) {
                quantumHatch.appcompat$bindFastAdapter(null);
                return;
            }
            final QuantumAccessStorageAdapter fastAdapter = new QuantumAccessStorageAdapter(
                new GtliteQuantumStorageBackend(quantumHatch, this.description));
            quantumHatch.appcompat$bindFastAdapter(fastAdapter);
            storageMounts.mount(fastAdapter, quantumHatch.appcompat$getPriority());
            return;
        }
        final IItemStorageChannel itemChannel = resolveItemChannel();
        if (itemChannel != null) {
            mountChannel(storageMounts, itemChannel);
        }
        final IFluidStorageChannel fluidChannel = resolveFluidChannel();
        if (fluidChannel != null) {
            mountChannel(storageMounts, fluidChannel);
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private <T extends IAEStack<T>> void mountChannel(final IStorageMounts storageMounts,
                                                      final IStorageChannel<T> channel) {
        final List<IMEInventoryHandler> cells = this.provider.getCellArray(channel);
        if (cells == null || cells.isEmpty()) {
            return;
        }
        for (final IMEInventoryHandler rawHandler : cells) {
            if (rawHandler == null) {
                continue;
            }
            final IMEInventoryHandler<T> handler = (IMEInventoryHandler<T>) rawHandler;
            storageMounts.mount(new LegacyMEStorageAdapter<>(channel, handler, this.description), handler.getPriority());
        }
    }

    private IItemStorageChannel resolveItemChannel() {
        if (this.useExplicitChannels) {
            return this.explicitItemChannel;
        }
        if (AEApi.instance() == null || AEApi.instance().storage() == null) {
            return null;
        }
        return AEApi.instance().storage().getStorageChannel(IItemStorageChannel.class);
    }

    private IFluidStorageChannel resolveFluidChannel() {
        if (this.useExplicitChannels) {
            return this.explicitFluidChannel;
        }
        if (AEApi.instance() == null || AEApi.instance().storage() == null) {
            return null;
        }
        return AEApi.instance().storage().getStorageChannel(IFluidStorageChannel.class);
    }

    static final class LegacyMEStorageAdapter<T extends IAEStack<T>> implements MEStorageMonitor {

        private final IStorageChannel<T> channel;
        private final IMEInventoryHandler<T> handler;
        private final String description;
        private final Map<MEStorageChangeListener, Object> listeners = new IdentityHashMap<>();

        LegacyMEStorageAdapter(final IStorageChannel<T> channel,
                               final IMEInventoryHandler<T> handler,
                               final String description) {
            this.channel = channel;
            this.handler = handler;
            this.description = description;
        }

        @Override
        public void addListener(final MEStorageChangeListener listener, final Object verificationToken) {
            Objects.requireNonNull(listener, "listener");
            if (this.listeners.containsKey(listener)) {
                throw new IllegalStateException("Listener already registered");
            }
            this.listeners.put(listener, verificationToken);
        }

        @Override
        public void removeListener(final MEStorageChangeListener listener) {
            if (listener != null) {
                this.listeners.remove(listener);
            }
        }

        @Override
        public boolean isPreferredStorageFor(final AEKey what, final IActionSource source) {
            if (what == null || !GtceuAeKeyBridge.matchesChannel(this.channel, what)) {
                return false;
            }
            final T probe = castStack(GtceuAeKeyBridge.toOldStack(what, 1L));
            return this.handler.isPrioritized(probe);
        }

        @Override
        public boolean isStickyStorageFor(final AEKey what, final IActionSource source) {
            if (what == null || !GtceuAeKeyBridge.matchesChannel(this.channel, what) || !this.handler.isSticky()) {
                return false;
            }
            final AccessRestriction access = this.handler.getAccess();
            if (access == null || !access.hasPermission(AccessRestriction.WRITE)) {
                return false;
            }
            final T probe = castStack(GtceuAeKeyBridge.toOldStack(what, 1L));
            return this.handler.isPrioritized(probe);
        }

        @Override
        public long insert(final AEKey what, final long amount, final Actionable mode, final IActionSource source) {
            MEStorage.checkPreconditions(what, amount, mode, source);
            if (amount <= 0 || !GtceuAeKeyBridge.matchesChannel(this.channel, what)) {
                return 0L;
            }
            final AccessRestriction access = this.handler.getAccess();
            if (access == null || !access.hasPermission(AccessRestriction.WRITE)) {
                return 0L;
            }
            final T input = castStack(GtceuAeKeyBridge.toOldStack(what, amount));
            if (!this.handler.canAccept(input)) {
                return 0L;
            }
            final T remainder = this.handler.injectItems(input, toOldActionable(mode),
                appeng.api.networking.security.IActionSource.empty());
            final long remaining = remainder == null ? 0L : Math.max(0L, remainder.getStackSize());
            final long inserted = Math.max(0L, amount - remaining);
            if (mode == Actionable.MODULATE && inserted > 0L) {
                notifyStackChange(what, inserted);
            }
            return inserted;
        }

        @Override
        public long extract(final AEKey what, final long amount, final Actionable mode, final IActionSource source) {
            MEStorage.checkPreconditions(what, amount, mode, source);
            if (amount <= 0 || !GtceuAeKeyBridge.matchesChannel(this.channel, what)) {
                return 0L;
            }
            final AccessRestriction access = this.handler.getAccess();
            if (access == null || !access.hasPermission(AccessRestriction.READ)) {
                return 0L;
            }
            final T request = castStack(GtceuAeKeyBridge.toOldStack(what, amount));
            final T extracted = this.handler.extractItems(request, toOldActionable(mode),
                appeng.api.networking.security.IActionSource.empty());
            if (extracted == null || extracted.getStackSize() <= 0L) {
                return 0L;
            }
            final long taken = Math.min(amount, extracted.getStackSize());
            if (mode == Actionable.MODULATE && taken > 0L) {
                notifyStackChange(what, -taken);
            }
            return taken;
        }

        @Override
        public void getAvailableStacks(final KeyCounter out) {
            if (out == null) {
                return;
            }
            final IItemList<T> available = this.handler.getAvailableItems(LegacyAeStorageBridge.createList(this.channel));
            if (available == null) {
                return;
            }
            for (final T stack : available) {
                if (stack == null || stack.getStackSize() <= 0L) {
                    continue;
                }
                final AEKey key = GtceuAeKeyBridge.toKey(stack);
                if (key != null) {
                    out.add(key, stack.getStackSize());
                }
            }
        }

        @Override
        public ITextComponent getDescription() {
            return new TextComponentString(this.description);
        }

        private void notifyStackChange(final AEKey what, final long delta) {
            if (this.listeners.isEmpty() || delta == 0L) {
                return;
            }
            final List<Map.Entry<MEStorageChangeListener, Object>> snapshot = new ArrayList<>(this.listeners.entrySet());
            for (final Map.Entry<MEStorageChangeListener, Object> entry : snapshot) {
                final MEStorageChangeListener listener = entry.getKey();
                if (!this.listeners.containsKey(listener)) {
                    continue;
                }
                if (!listener.isValid(entry.getValue())) {
                    this.listeners.remove(listener);
                    continue;
                }
                listener.onStackChange(what, delta);
            }
        }

        private static appeng.api.config.Actionable toOldActionable(final Actionable mode) {
            return mode == Actionable.SIMULATE
                ? appeng.api.config.Actionable.SIMULATE
                : appeng.api.config.Actionable.MODULATE;
        }

        @SuppressWarnings("unchecked")
        private T castStack(final IAEStack<?> stack) {
            return (T) stack;
        }
    }
}
