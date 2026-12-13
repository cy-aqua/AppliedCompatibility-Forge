package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.implementations.blockentities.PatternContainerGroup;
import ae2.api.inventories.InternalInventory;
import ae2.api.inventories.VersionedInternalInventory;
import ae2.api.networking.IGrid;
import ae2.api.networking.IManagedGridNode;
import ae2.api.networking.crafting.ICraftingProvider;
import ae2.api.stacks.AEItemKey;
import ae2.helpers.patternprovider.PatternContainer;
import ae2.text.TextComponentItemStack;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import net.minecraft.block.state.IBlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IWorldNameable;
import net.minecraft.world.World;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Objects;

/**
 * Exposes GTLiteCore's {@code PartMachineMECraftingPatternInputHatch} to AE2 Supergiant as a
 * {@link PatternContainer} grid node service so it appears in pattern terminals, supports
 * pattern upload into its 36-slot {@code patternInventory}, and supports renaming.
 */
public final class GtceuPatternHatchContainer implements PatternContainer {

    public static final String PATTERN_INPUT_HATCH_CLASS =
        "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputHatch";
    private static final String REAL_PATTERN_INVENTORY_CLASS =
        PATTERN_INPUT_HATCH_CLASS + "$PatternInventory";
    public static final String DEFAULT_HATCH_TRANSLATION_KEY =
        "gtlitecore.machine.me_crafting_pattern_input_hatch.name";

    /**
     * Deterministic GTCEu custom-data discriminator used to synchronize {@link MetaTileEntityHolder}
     * runtime {@code customName} changes to already-tracking clients.
     */
    public static final int CUSTOM_NAME_SYNC_ID = 19001;

    private final @Nullable IManagedGridNode managedNode;
    private final @Nullable TileEntity holder;
    private final Object hatch;
    private final PatternHatchInternalInventory terminalInventory;

    public GtceuPatternHatchContainer(@Nullable IManagedGridNode managedNode,
                                      @Nullable TileEntity holder,
                                      Object hatch) {
        this.managedNode = managedNode;
        this.holder = holder;
        this.hatch = Objects.requireNonNull(hatch, "hatch");
        this.terminalInventory = new PatternHatchInternalInventory();
    }

    /** Returns {@code true} if {@code machine} is an instance of GTLiteCore's pattern input hatch. */
    public static boolean isPatternInputHatch(@Nullable Object machine) {
        if (machine == null) {
            return false;
        }
        for (Class<?> type = machine.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            if (PATTERN_INPUT_HATCH_CLASS.equals(type.getName())) {
                return true;
            }
        }
        return false;
    }

    @Override
    @Nullable
    public IGrid getGrid() {
        return this.managedNode == null ? null : this.managedNode.getGrid();
    }

    @Override
    public InternalInventory getTerminalPatternInventory() {
        return this.terminalInventory;
    }

    @Override
    public boolean containsPattern(AEItemKey pattern) {
        if (pattern == null) {
            return false;
        }
        int size = this.terminalInventory.size();
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = this.terminalInventory.getStackInSlot(slot);
            if (!stack.isEmpty() && pattern.matches(stack)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public PatternContainerGroup getTerminalGroup() {
        ItemStack hatchStack = readStackForm(this.hatch);
        AEItemKey hatchIcon = isUsableDisplayStack(hatchStack) ? AEItemKey.of(hatchStack) : null;

        if (this.holder instanceof IWorldNameable nameable && nameable.hasCustomName()) {
            ITextComponent customName = resolveCustomDisplayName(nameable);
            if (customName != null) {
                return new PatternContainerGroup(hatchIcon, customName, Collections.emptyList());
            }
        }

        Object controller = resolveValidController(this.hatch);
        if (controller != null) {
            ItemStack controllerStack = readStackForm(controller);
            AEItemKey controllerIcon = isUsableDisplayStack(controllerStack)
                ? AEItemKey.of(controllerStack)
                : hatchIcon;
            ITextComponent controllerName = resolveControllerDisplayName(controller, controllerStack);
            if (controllerName != null) {
                return new PatternContainerGroup(controllerIcon, controllerName, Collections.emptyList());
            }
        }

        ITextComponent hatchName = resolveMachineDisplayName(this.hatch, hatchStack);
        if (hatchName == null && this.holder instanceof IWorldNameable nameable) {
            ITextComponent holderDisplay = nameable.getDisplayName();
            if (isUsableDisplayName(holderDisplay)) {
                hatchName = holderDisplay;
            }
        }
        if (hatchName == null) {
            hatchName = new TextComponentTranslation(DEFAULT_HATCH_TRANSLATION_KEY);
        }
        return new PatternContainerGroup(hatchIcon, hatchName, Collections.emptyList());
    }

    @Override
    @Nullable
    public TileEntity getTerminalBlockEntity() {
        return this.holder;
    }

    @Override
    public boolean canEditTerminalName() {
        return true;
    }

    @Override
    public void setTerminalCustomName(@Nullable String name) {
        String normalized = normalizeCustomName(name);
        if (this.holder == null) {
            return;
        }

        applyHolderCustomName(this.holder, normalized);
        this.holder.markDirty();

        World world = this.holder.getWorld();
        BlockPos pos = this.holder.getPos();
        if (world != null && !world.isRemote && pos != null) {
            IBlockState state = world.getBlockState(pos);
            world.notifyBlockUpdate(pos, state, state, 3);
        }

        if (this.hatch instanceof PatternHatchSyncAccess syncAccess) {
            syncAccess.appcompat$syncCustomNameNow(normalized);
        }
    }

    public static @Nullable String normalizeCustomName(@Nullable String name) {
        return name == null || name.isEmpty() ? null : name;
    }

    /** Encodes a custom name update payload into a GTCEu custom-data {@link PacketBuffer}. */
    public static void writeCustomNameSync(PacketBuffer buf, @Nullable String customName) {
        buf.writeString(customName == null ? "" : customName);
    }

    /** Decodes and applies a GTCEu custom-data {@link PacketBuffer} payload on the client holder. */
    public static void applyCustomNameSync(@Nullable Object holder, PacketBuffer buf) {
        String synced = buf.readString(32767);
        String normalized = normalizeCustomName(synced);
        if (holder == null) {
            return;
        }
        String current = null;
        if (holder instanceof IWorldNameable nameable && nameable.hasCustomName()) {
            current = normalizeCustomName(nameable.getName());
        }
        if (!Objects.equals(current, normalized)) {
            applyHolderCustomName(holder, normalized);
        }
    }

    private static void applyHolderCustomName(Object holder, @Nullable String normalized) {
        if (holder instanceof MetaTileEntityHolder mteHolder) {
            if (mteHolder.getWorld() != null) {
                mteHolder.setCustomName(normalized);
                return;
            }
            // MetaTileEntityHolder.setCustomName dereferences this.world.isRemote without a null check;
            // fall back to updating the backing field when detached (e.g. headless unit tests).
            if (writeField(mteHolder, "customName", normalized)) {
                return;
            }
        }
        try {
            Method setter = holder.getClass().getMethod("setCustomName", String.class);
            setter.invoke(holder, normalized);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Holder does not expose setCustomName(String).
        }
    }

    private static @Nullable ITextComponent resolveCustomDisplayName(IWorldNameable nameable) {
        ITextComponent displayName = nameable.getDisplayName();
        if (isUsableDisplayName(displayName)) {
            return displayName;
        }
        String raw = normalizeCustomName(nameable.getName());
        return raw != null && !isUnnamedText(raw) ? new TextComponentString(raw) : null;
    }

    private static @Nullable ITextComponent resolveControllerDisplayName(Object controller, ItemStack controllerStack) {
        Object ctrlHolder = invokeNoArg(controller, "getHolder");
        if (ctrlHolder instanceof IWorldNameable nameable && nameable.hasCustomName()) {
            ITextComponent customName = resolveCustomDisplayName(nameable);
            if (customName != null) {
                return customName;
            }
        }
        return resolveMachineDisplayName(controller, controllerStack);
    }

    private static @Nullable ITextComponent resolveMachineDisplayName(Object machine, ItemStack stackForm) {
        if (isUsableDisplayStack(stackForm)) {
            return TextComponentItemStack.of(stackForm);
        }
        String metaFullName = readMetaFullName(machine);
        if (metaFullName != null) {
            return new TextComponentTranslation(metaFullName);
        }
        return null;
    }

    private static @Nullable Object resolveValidController(Object hatch) {
        Object direct = invokeNoArg(hatch, "getController");
        if (PatternSlotInspector.isControllerValid(direct)) {
            return direct;
        }
        if (hatch instanceof SharedControllerAccess access) {
            SharedControllerTracker trackers = access.appcompat$trackers();
            if (trackers != null) {
                for (Object controller : trackers.controllers()) {
                    if (PatternSlotInspector.isControllerValid(controller)) {
                        return controller;
                    }
                }
            }
        }
        return null;
    }

    private static ItemStack readStackForm(@Nullable Object machine) {
        Object value = invokeNoArg(machine, "getStackForm");
        return value instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    private static @Nullable String readMetaFullName(@Nullable Object machine) {
        Object value = invokeNoArg(machine, "getMetaFullName");
        if (value instanceof String text && !isUnnamedText(text)) {
            return text;
        }
        return null;
    }

    private static boolean isUsableDisplayStack(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (isUnnamedText(stack.getTranslationKey())) {
            return false;
        }
        return !isUnnamedText(stack.getDisplayName());
    }

    private static boolean isUsableDisplayName(@Nullable ITextComponent component) {
        if (component == null) {
            return false;
        }
        String text = component.getUnformattedText();
        return text != null && !text.trim().isEmpty() && !isUnnamedText(text);
    }

    private static boolean isUnnamedText(@Nullable String text) {
        if (text == null) {
            return true;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty()
            || "unnamed".equals(trimmed)
            || "unnamed.name".equals(trimmed)
            || "tile.unnamed".equals(trimmed)
            || "tile.unnamed.name".equals(trimmed)
            || "item.unnamed".equals(trimmed)
            || "item.unnamed.name".equals(trimmed);
    }

    private static @Nullable Object invokeNoArg(@Nullable Object target, String methodName) {
        if (target == null) {
            return null;
        }
        try {
            Method method = target.getClass().getMethod(methodName);
            return method.invoke(target);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static @Nullable Object readField(Object target, String fieldName) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep searching superclasses.
            }
        }
        return null;
    }

    private static boolean writeField(Object target, String fieldName, @Nullable Object value) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return true;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep searching superclasses.
            }
        }
        return false;
    }

    private static @Nullable Method findDeclaredMethod(Class<?> startType, String name, Class<?>... params) {
        for (Class<?> type = startType; type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Method method = type.getDeclaredMethod(name, params);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException ignored) {
                // Keep searching superclasses.
            }
        }
        return null;
    }

    private final class PatternHatchInternalInventory implements VersionedInternalInventory {

        private long localVersion;
        private @Nullable Method onPatternChangeMethod;
        private boolean onPatternChangeResolved;
        private @Nullable Method postMEPatternChangeMethod;
        private boolean postMEPatternChangeResolved;

        private @Nullable IItemHandlerModifiable resolveBackingHandler() {
            Object raw = readField(GtceuPatternHatchContainer.this.hatch, "patternInventory");
            return raw instanceof IItemHandlerModifiable handler ? handler : null;
        }

        @Override
        public long getContentsVersion() {
            long external = GtceuPatternHatchContainer.this.hatch instanceof PatternHatchSyncAccess access
                ? access.appcompat$getPatternInventoryVersion()
                : 0L;
            return this.localVersion + external;
        }

        @Override
        public int size() {
            IItemHandlerModifiable handler = resolveBackingHandler();
            return handler == null ? 0 : handler.getSlots();
        }

        @Override
        public int getSlotLimit(int slot) {
            IItemHandlerModifiable handler = resolveBackingHandler();
            if (handler == null || slot < 0 || slot >= handler.getSlots()) {
                return 1;
            }
            int limit = handler.getSlotLimit(slot);
            return limit <= 0 ? 1 : Math.min(1, limit);
        }

        @Override
        public ItemStack getStackInSlot(int slotIndex) {
            IItemHandlerModifiable handler = resolveBackingHandler();
            if (handler == null || slotIndex < 0 || slotIndex >= handler.getSlots()) {
                return ItemStack.EMPTY;
            }
            ItemStack stack = handler.getStackInSlot(slotIndex);
            return stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            IItemHandlerModifiable handler = resolveBackingHandler();
            if (handler == null || slot < 0 || slot >= handler.getSlots()) {
                return false;
            }
            if (stack == null || stack.isEmpty()) {
                return true;
            }
            return handler.isItemValid(slot, stack);
        }

        @Override
        public void setItemDirect(int slotIndex, ItemStack stack) {
            IItemHandlerModifiable handler = resolveBackingHandler();
            if (handler == null || slotIndex < 0 || slotIndex >= handler.getSlots()) {
                return;
            }
            ItemStack toStore = stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
            handler.setStackInSlot(slotIndex, toStore);
            boolean handlerAlreadyNotifiesHatch = REAL_PATTERN_INVENTORY_CLASS.equals(handler.getClass().getName());
            notifyPatternChanged(slotIndex, toStore, !handlerAlreadyNotifiesHatch);
        }

        @Override
        public void sendChangeNotification(int slot) {
            notifyPatternChanged(slot, getStackInSlot(slot), true);
        }

        private void notifyPatternChanged(int slotIndex, ItemStack currentStack, boolean invokeOnPatternChange) {
            this.localVersion++;

            if (invokeOnPatternChange) {
                invokeOnPatternChange(slotIndex, currentStack);
            }

            boolean posted = invokePostMEPatternChange();
            if (posted) {
                writeField(GtceuPatternHatchContainer.this.hatch, "needPatternSync", Boolean.FALSE);
            } else if (GtceuPatternHatchContainer.this.managedNode != null
                && GtceuPatternHatchContainer.this.managedNode.isReady()) {
                ICraftingProvider.requestUpdate(GtceuPatternHatchContainer.this.managedNode);
            }

            if (GtceuPatternHatchContainer.this.holder != null) {
                GtceuPatternHatchContainer.this.holder.markDirty();
            }
        }

        private void invokeOnPatternChange(int slotIndex, ItemStack stack) {
            if (!this.onPatternChangeResolved) {
                this.onPatternChangeMethod = findDeclaredMethod(
                    GtceuPatternHatchContainer.this.hatch.getClass(),
                    "onPatternChange",
                    int.class,
                    ItemStack.class
                );
                this.onPatternChangeResolved = true;
            }
            if (this.onPatternChangeMethod == null) {
                return;
            }
            try {
                this.onPatternChangeMethod.invoke(GtceuPatternHatchContainer.this.hatch, slotIndex, stack);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep terminal operation resilient if the backing hatch is a lightweight stub.
            }
        }

        private boolean invokePostMEPatternChange() {
            if (!this.postMEPatternChangeResolved) {
                this.postMEPatternChangeMethod = findDeclaredMethod(
                    GtceuPatternHatchContainer.this.hatch.getClass(),
                    "postMEPatternChange"
                );
                this.postMEPatternChangeResolved = true;
            }
            if (this.postMEPatternChangeMethod == null) {
                return false;
            }
            try {
                Object result = this.postMEPatternChangeMethod.invoke(GtceuPatternHatchContainer.this.hatch);
                return Boolean.TRUE.equals(result);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                return false;
            }
        }
    }
}
