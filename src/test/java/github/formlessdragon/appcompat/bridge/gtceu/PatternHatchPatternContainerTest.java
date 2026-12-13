package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.implementations.blockentities.PatternContainerGroup;
import ae2.api.inventories.InternalInventory;
import ae2.api.inventories.VersionedInternalInventory;
import ae2.api.networking.IGrid;
import ae2.api.networking.IGridNode;
import ae2.api.networking.IGridNodeService;
import ae2.api.networking.IManagedGridNode;
import ae2.api.stacks.AEItemKey;
import ae2.helpers.patternprovider.PatternContainer;
import ae2.me.service.ActivePatternProviderDirectory;
import gregtech.api.metatileentity.MetaTileEntityHolder;
import io.netty.buffer.Unpooled;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.IWorldNameable;
import net.minecraft.world.World;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for {@link GtceuPatternHatchContainer} and {@link GtceuManagedNodeHost}
 * PatternContainer service registration:
 * <ul>
 *     <li>36-slot {@code patternInventory} wrapping, write/extract callbacks, and {@link VersionedInternalInventory} versioning</li>
 *     <li>{@code containsPattern(AEItemKey)} scanning across all 36 slots with NBT precision</li>
 *     <li>{@code getTerminalGroup()} custom Chinese names, multiblock controller fallback, and hatch fallback (never unnamed.name)</li>
 *     <li>{@code setTerminalCustomName(String)} persistence, dirty/block update notifications, and UTF-8 client sync roundtrip</li>
 *     <li>{@link GtceuManagedNodeHost} service registration and {@link ActivePatternProviderDirectory} discovery</li>
 * </ul>
 */
class PatternHatchPatternContainerTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
    }

    private static Unsafe unsafe() throws Exception {
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return (Unsafe) f.get(null);
    }

    private static ItemStack encodedPattern(String recipeId) {
        ItemStack stack = new ItemStack(Items.PAPER, 1);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("recipeId", recipeId);
        stack.setTagCompound(tag);
        return stack;
    }

    private static IGrid stubGrid() {
        return (IGrid) Proxy.newProxyInstance(
            IGrid.class.getClassLoader(),
            new Class<?>[] { IGrid.class },
            (proxy, method, args) -> {
                if ("equals".equals(method.getName())) {
                    return proxy == args[0];
                }
                if ("hashCode".equals(method.getName())) {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(method.getName())) {
                    return "StubGrid";
                }
                return null;
            }
        );
    }

    private static IManagedGridNode stubManagedNode(IGrid grid, Map<Class<?>, Object> services) {
        return (IManagedGridNode) Proxy.newProxyInstance(
            IManagedGridNode.class.getClassLoader(),
            new Class<?>[] { IManagedGridNode.class },
            (proxy, method, args) -> {
                String name = method.getName();
                if ("getGrid".equals(name)) {
                    return grid;
                }
                if ("isReady".equals(name)) {
                    return grid != null;
                }
                if ("addService".equals(name)) {
                    services.put((Class<?>) args[0], args[1]);
                    return proxy;
                }
                if (method.getReturnType() == boolean.class) {
                    return false;
                }
                return null;
            }
        );
    }

    private static RecordingWorld newRecordingWorld() throws Exception {
        RecordingWorld world = (RecordingWorld) unsafe().allocateInstance(RecordingWorld.class);
        // Unsafe.allocateInstance leaves World.isRemote == false (server world).
        world.blockUpdates = new ArrayList<>();
        world.chunkDirtyCalls = 0;
        return world;
    }

    public static final class RecordingWorld extends World {
        List<BlockPos> blockUpdates;
        int chunkDirtyCalls;
        int lastUpdateFlags;

        protected RecordingWorld() {
            super(null, null, null, null, false);
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected boolean isChunkLoaded(int x, int z, boolean allowEmpty) {
            return true;
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            return Blocks.STONE.getDefaultState();
        }

        @Override
        public void notifyBlockUpdate(BlockPos pos, IBlockState oldState, IBlockState newState, int flags) {
            this.blockUpdates.add(pos);
            this.lastUpdateFlags = flags;
        }

        @Override
        public void markChunkDirty(BlockPos pos, TileEntity unusedTileEntity) {
            this.chunkDirtyCalls++;
        }
    }

    public static final class StubHolderTile extends TileEntity implements IWorldNameable {
        @Nullable String customName;
        int markDirtyCalls;
        String defaultDisplayName = "GT Pattern Hatch";

        @Override
        public void markDirty() {
            this.markDirtyCalls++;
            if (getWorld() != null && getPos() != null) {
                getWorld().markChunkDirty(getPos(), this);
            }
        }

        public void setCustomName(@Nullable String name) {
            this.customName = name;
        }

        @Override
        public String getName() {
            return this.customName == null ? "" : this.customName;
        }

        @Override
        public boolean hasCustomName() {
            return this.customName != null && !this.customName.isEmpty();
        }

        @Override
        public ITextComponent getDisplayName() {
            if (hasCustomName()) {
                return new TextComponentString(this.customName);
            }
            return new TextComponentString(this.defaultDisplayName);
        }
    }

    public static final class StubController {
        ItemStack stackForm = ItemStack.EMPTY;
        String metaFullName = "gregtech.machine.electric_blast_furnace.name";
        boolean valid = true;
        @Nullable Object holder;

        public ItemStack getStackForm() {
            return this.stackForm;
        }

        public String getMetaFullName() {
            return this.metaFullName;
        }

        public boolean isValid() {
            return this.valid;
        }

        public @Nullable Object getHolder() {
            return this.holder;
        }
    }

    public static final class StubPatternHatch implements PatternHatchSyncAccess {
        final ItemStackHandler patternInventory = new ItemStackHandler(36);
        final List<Integer> changedSlots = new ArrayList<>();
        final List<ItemStack> changedStacks = new ArrayList<>();
        int postPatternChangeCalls;
        boolean postPatternChangeResult = true;
        boolean needPatternSync = true;
        long externalVersion;
        final List<String> syncedCustomNames = new ArrayList<>();
        ItemStack stackForm = new ItemStack(Items.COMPASS).setStackDisplayName("ME Crafting Pattern Input Hatch");
        String metaFullName = "gtlitecore.machine.me_crafting_pattern_input_hatch.name";
        @Nullable Object controller;

        private void onPatternChange(int slot, ItemStack stack) {
            this.changedSlots.add(slot);
            this.changedStacks.add(stack == null ? ItemStack.EMPTY : stack.copy());
            this.needPatternSync = true;
        }

        private boolean postMEPatternChange() {
            this.postPatternChangeCalls++;
            return this.postPatternChangeResult;
        }

        public ItemStack getStackForm() {
            return this.stackForm;
        }

        public String getMetaFullName() {
            return this.metaFullName;
        }

        public @Nullable Object getController() {
            return this.controller;
        }

        @Override
        public long appcompat$getPatternInventoryVersion() {
            return this.externalVersion;
        }

        @Override
        public void appcompat$syncCustomNameNow(@Nullable String customName) {
            this.syncedCustomNames.add(customName);
        }
    }

    @Test
    void thirtySixSlotInventoryTriggersCallbacksUpdatesVersionAndHonorsSimulation() {
        IGrid grid = stubGrid();
        Map<Class<?>, Object> services = new HashMap<>();
        IManagedGridNode managedNode = stubManagedNode(grid, services);
        StubHolderTile holder = new StubHolderTile();
        StubPatternHatch hatch = new StubPatternHatch();

        GtceuPatternHatchContainer container = new GtceuPatternHatchContainer(managedNode, holder, hatch);
        assertSame(grid, container.getGrid());
        assertSame(holder, container.getTerminalBlockEntity());

        InternalInventory inv = container.getTerminalPatternInventory();
        assertSame(inv, container.getTerminalPatternInventory(), "inventory view identity must be stable for caching");
        assertInstanceOf(VersionedInternalInventory.class, inv);
        VersionedInternalInventory versioned = (VersionedInternalInventory) inv;

        assertEquals(36, inv.size());
        assertEquals(1, inv.getSlotLimit(0));
        assertEquals(1, inv.getSlotLimit(35));

        long v0 = versioned.getContentsVersion();
        ItemStack patternA = encodedPattern("ebf_steel");

        // Simulation must never mutate backing storage, callbacks, or version.
        assertTrue(inv.insertItem(0, patternA, true).isEmpty());
        assertTrue(hatch.patternInventory.getStackInSlot(0).isEmpty());
        assertEquals(0, hatch.changedSlots.size());
        assertEquals(0, hatch.postPatternChangeCalls);
        assertEquals(v0, versioned.getContentsVersion());

        // Real insert into slot 0 writes count=1, triggers onPatternChange & postMEPatternChange, bumps version.
        ItemStack stackOfTwo = encodedPattern("ebf_steel");
        stackOfTwo.setCount(2);
        ItemStack overflow = inv.insertItem(0, stackOfTwo, false);
        assertEquals(1, overflow.getCount(), "slot limit of 1 must leave overflow of 1");
        assertEquals(1, hatch.patternInventory.getStackInSlot(0).getCount());
        assertEquals(List.of(0), hatch.changedSlots);
        assertEquals(1, hatch.postPatternChangeCalls);
        assertFalse(hatch.needPatternSync, "successful postMEPatternChange clears deferred sync flag");
        assertTrue(holder.markDirtyCalls >= 1);
        long v1 = versioned.getContentsVersion();
        assertTrue(v1 > v0);

        // Returned stack must be a defensive copy.
        ItemStack observed = inv.getStackInSlot(0);
        observed.setCount(42);
        assertEquals(1, hatch.patternInventory.getStackInSlot(0).getCount());

        // Direct write to slot 35 (last slot).
        ItemStack patternB = encodedPattern("lcr_sulfuric_acid");
        inv.setItemDirect(35, patternB);
        assertTrue(ItemStack.areItemStacksEqual(patternB, hatch.patternInventory.getStackInSlot(35)));
        assertEquals(List.of(0, 35), hatch.changedSlots);
        assertEquals(2, hatch.postPatternChangeCalls);
        long v2 = versioned.getContentsVersion();
        assertTrue(v2 > v1);

        // Simulated extract leaves slot 35 intact and does not bump version.
        ItemStack simExtracted = inv.extractItem(35, 1, true);
        assertFalse(simExtracted.isEmpty());
        assertFalse(hatch.patternInventory.getStackInSlot(35).isEmpty());
        assertEquals(v2, versioned.getContentsVersion());
        assertEquals(2, hatch.postPatternChangeCalls);

        // Real extract clears slot 0, notifies onPatternChange(0, EMPTY) & postMEPatternChange, bumps version.
        ItemStack extracted = inv.extractItem(0, 1, false);
        assertFalse(extracted.isEmpty());
        assertTrue(hatch.patternInventory.getStackInSlot(0).isEmpty());
        assertEquals(List.of(0, 35, 0), hatch.changedSlots);
        assertTrue(hatch.changedStacks.get(2).isEmpty());
        assertEquals(3, hatch.postPatternChangeCalls);
        long v3 = versioned.getContentsVersion();
        assertTrue(v3 > v2);

        // Out-of-band GUI change bumps external version and advances VersionedInternalInventory.
        hatch.externalVersion++;
        long v4 = versioned.getContentsVersion();
        assertTrue(v4 > v3);
    }

    @Test
    void containsPatternChecksAllThirtySixSlotsWithNbtPrecision() {
        StubHolderTile holder = new StubHolderTile();
        StubPatternHatch hatch = new StubPatternHatch();
        GtceuPatternHatchContainer container = new GtceuPatternHatchContainer(null, holder, hatch);

        ItemStack patternStart = encodedPattern("recipe_slot_0");
        ItemStack patternMid = encodedPattern("recipe_slot_17");
        ItemStack patternEnd = encodedPattern("recipe_slot_35");
        ItemStack patternAbsent = encodedPattern("recipe_absent");

        container.getTerminalPatternInventory().setItemDirect(0, patternStart);
        container.getTerminalPatternInventory().setItemDirect(17, patternMid);
        container.getTerminalPatternInventory().setItemDirect(35, patternEnd);

        assertTrue(container.containsPattern(AEItemKey.of(patternStart)));
        assertTrue(container.containsPattern(AEItemKey.of(patternMid)));
        assertTrue(container.containsPattern(AEItemKey.of(patternEnd)));
        assertFalse(container.containsPattern(AEItemKey.of(patternAbsent)));
        assertFalse(container.containsPattern(null));

        container.getTerminalPatternInventory().setItemDirect(35, ItemStack.EMPTY);
        assertFalse(container.containsPattern(AEItemKey.of(patternEnd)));
    }

    @Test
    void terminalGroupUsesCustomChineseNameOrFallsBackToControllerAndHatchWithoutUnnamed() {
        StubHolderTile holder = new StubHolderTile();
        StubPatternHatch hatch = new StubPatternHatch();
        ItemStack hatchStack = new ItemStack(Items.COMPASS).setStackDisplayName("ME Crafting Pattern Input Hatch");
        hatch.stackForm = hatchStack;

        GtceuPatternHatchContainer container = new GtceuPatternHatchContainer(null, holder, hatch);

        // 1. Custom Chinese name on MetaTileEntityHolder takes priority and uses hatch icon.
        holder.setCustomName("高炉样板仓-1号");
        PatternContainerGroup customGroup = container.getTerminalGroup();
        assertEquals(AEItemKey.of(hatchStack), customGroup.icon());
        assertEquals("高炉样板仓-1号", customGroup.name().getUnformattedText());
        assertTrue(customGroup.tooltip().isEmpty());

        // 2. Clearing custom name falls back to attached multiblock controller icon + name.
        holder.setCustomName(null);
        StubController controller = new StubController();
        ItemStack ebfStack = new ItemStack(Items.BLAZE_POWDER).setStackDisplayName("Electric Blast Furnace");
        controller.stackForm = ebfStack;
        hatch.controller = controller;

        PatternContainerGroup controllerGroup = container.getTerminalGroup();
        assertEquals(AEItemKey.of(ebfStack), controllerGroup.icon());
        assertEquals("Electric Blast Furnace", controllerGroup.name().getUnformattedText());

        // 3. If the controller's own holder has a custom Chinese name, inherit it.
        StubHolderTile controllerHolder = new StubHolderTile();
        controllerHolder.setCustomName("大型化工反应器-主线");
        controller.holder = controllerHolder;
        PatternContainerGroup namedControllerGroup = container.getTerminalGroup();
        assertEquals(AEItemKey.of(ebfStack), namedControllerGroup.icon());
        assertEquals("大型化工反应器-主线", namedControllerGroup.name().getUnformattedText());

        // 4. Standalone hatch (no controller) falls back to hatch stack form + display name.
        hatch.controller = null;
        PatternContainerGroup standaloneGroup = container.getTerminalGroup();
        assertEquals(AEItemKey.of(hatchStack), standaloneGroup.icon());
        assertEquals("ME Crafting Pattern Input Hatch", standaloneGroup.name().getUnformattedText());

        // 5. Even if stack form returns an "unnamed.name" placeholder, never emit unnamed.name.
        hatch.stackForm = new ItemStack(Items.STICK).setStackDisplayName("unnamed.name");
        PatternContainerGroup safeFallback = container.getTerminalGroup();
        assertInstanceOf(TextComponentTranslation.class, safeFallback.name());
        assertEquals(hatch.metaFullName, ((TextComponentTranslation) safeFallback.name()).getKey());
        assertNotEquals("unnamed.name", safeFallback.name().getUnformattedText());
    }

    @Test
    void setTerminalCustomNamePersistsNotifiesWorldAndRoundTripsUtf8ClientSync() throws Exception {
        RecordingWorld serverWorld = newRecordingWorld();
        BlockPos pos = new BlockPos(12, 64, -34);
        StubHolderTile serverHolder = new StubHolderTile();
        serverHolder.setWorld(serverWorld);
        serverHolder.setPos(pos);
        StubPatternHatch hatch = new StubPatternHatch();

        GtceuPatternHatchContainer container = new GtceuPatternHatchContainer(null, serverHolder, hatch);
        assertTrue(container.canEditTerminalName());
        assertSame(serverHolder, container.getTerminalBlockEntity());
        assertFalse(serverHolder.hasCustomName());

        // Set Chinese custom name.
        String chineseName = "量子装配线-样板仓-01";
        container.setTerminalCustomName(chineseName);

        assertTrue(serverHolder.hasCustomName());
        assertEquals(chineseName, serverHolder.getName());
        assertEquals(chineseName, serverHolder.getDisplayName().getUnformattedText());
        assertEquals(chineseName, container.getTerminalGroup().name().getUnformattedText());
        assertEquals(1, serverHolder.markDirtyCalls, "holder must be marked dirty");
        assertEquals(1, serverWorld.chunkDirtyCalls, "world chunk must be marked dirty");
        assertEquals(List.of(pos), serverWorld.blockUpdates, "must call notifyBlockUpdate");
        assertEquals(3, serverWorld.lastUpdateFlags);
        assertEquals(List.of(chineseName), hatch.syncedCustomNames);

        // Verify live client sync PacketBuffer roundtrip preserves Chinese UTF-8 with zero leftover bytes.
        StubHolderTile clientHolder = new StubHolderTile();
        PacketBuffer setBuf = new PacketBuffer(Unpooled.buffer());
        try {
            GtceuPatternHatchContainer.writeCustomNameSync(setBuf, chineseName);
            GtceuPatternHatchContainer.applyCustomNameSync(clientHolder, setBuf);
            assertEquals(0, setBuf.readableBytes(), "client sync packet must consume all bytes for GT checkData");
        } finally {
            setBuf.release();
        }
        assertTrue(clientHolder.hasCustomName());
        assertEquals(chineseName, clientHolder.getName());
        assertEquals(chineseName, clientHolder.getDisplayName().getUnformattedText());

        // Clearing via empty string persists null and resets client holder.
        container.setTerminalCustomName("");
        assertFalse(serverHolder.hasCustomName());
        assertEquals("", serverHolder.getName());
        assertEquals(2, serverHolder.markDirtyCalls);
        assertEquals(2, serverWorld.blockUpdates.size());
        assertEquals(2, hatch.syncedCustomNames.size());
        assertNull(hatch.syncedCustomNames.get(1));

        PacketBuffer clearBuf = new PacketBuffer(Unpooled.buffer());
        try {
            GtceuPatternHatchContainer.writeCustomNameSync(clearBuf, null);
            GtceuPatternHatchContainer.applyCustomNameSync(clientHolder, clearBuf);
            assertEquals(0, clearBuf.readableBytes());
        } finally {
            clearBuf.release();
        }
        assertFalse(clientHolder.hasCustomName());
        assertEquals("", clientHolder.getName());

        // Verify fallback to default machine name after clearing custom name.
        assertEquals("ME Crafting Pattern Input Hatch", container.getTerminalGroup().name().getUnformattedText());

        // Also verify detached MetaTileEntityHolder customName field update works safely without NPE.
        MetaTileEntityHolder realHolder = (MetaTileEntityHolder) unsafe().allocateInstance(MetaTileEntityHolder.class);
        GtceuPatternHatchContainer realHolderContainer = new GtceuPatternHatchContainer(null, realHolder, hatch);
        realHolderContainer.setTerminalCustomName(chineseName);
        Field customNameField = MetaTileEntityHolder.class.getDeclaredField("customName");
        customNameField.setAccessible(true);
        assertEquals(chineseName, customNameField.get(realHolder));
        realHolderContainer.setTerminalCustomName(null);
        assertNull(customNameField.get(realHolder));
    }

    private static Object newSyntheticPatternHatchInstance() throws Exception {
        String internalName = GtceuPatternHatchContainer.PATTERN_INPUT_HATCH_CLASS.replace('.', '/');
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        byte[] bytes = cw.toByteArray();
        ClassLoader loader = new ClassLoader(PatternHatchPatternContainerTest.class.getClassLoader()) {
            Class<?> define() {
                return defineClass(GtceuPatternHatchContainer.PATTERN_INPUT_HATCH_CLASS, bytes, 0, bytes.length);
            }
        };
        Class<?> syntheticClass = (Class<?>) loader.getClass().getDeclaredMethod("define").invoke(loader);
        return unsafe().allocateInstance(syntheticClass);
    }

    @Test
    void managedNodeHostRegistersPatternContainerServiceForRealPatternHatchAndDirectoryDiscoversIt() throws Exception {
        Object syntheticHatch = newSyntheticPatternHatchInstance();
        assertTrue(GtceuPatternHatchContainer.isPatternInputHatch(syntheticHatch));
        assertFalse(GtceuPatternHatchContainer.isPatternInputHatch(new Object()));
        assertFalse(GtceuPatternHatchContainer.isPatternInputHatch(null));

        IGrid grid = stubGrid();
        Map<Class<?>, Object> registeredServices = new HashMap<>();
        IManagedGridNode managedNode = stubManagedNode(grid, registeredServices);

        GtceuManagedNodeHost host = (GtceuManagedNodeHost) unsafe().allocateInstance(GtceuManagedNodeHost.class);
        Field nodeField = GtceuManagedNodeHost.class.getDeclaredField("node");
        nodeField.setAccessible(true);
        nodeField.set(host, managedNode);

        MetaTileEntityHolder holder = (MetaTileEntityHolder) unsafe().allocateInstance(MetaTileEntityHolder.class);
        // Unrelated machine must not register PatternContainer.
        host.registerMachineServices(holder, new Object());
        assertFalse(registeredServices.containsKey(PatternContainer.class));

        // PartMachineMECraftingPatternInputHatch must register GtceuPatternHatchContainer.
        host.registerMachineServices(holder, syntheticHatch);

        Object service = registeredServices.get(PatternContainer.class);
        assertInstanceOf(GtceuPatternHatchContainer.class, service);
        PatternContainer registeredContainer = (PatternContainer) service;
        assertSame(grid, registeredContainer.getGrid());
        assertSame(holder, registeredContainer.getTerminalBlockEntity());
        assertTrue(registeredContainer.canEditTerminalName());

        // Verify ActivePatternProviderDirectory discovers the service-registered PatternContainer.
        ActivePatternProviderDirectory directory = new ActivePatternProviderDirectory(grid);
        IGridNode gridNode = (IGridNode) Proxy.newProxyInstance(
            IGridNode.class.getClassLoader(),
            new Class<?>[] { IGridNode.class },
            (proxy, method, args) -> {
                String name = method.getName();
                if ("getOwner".equals(name)) {
                    return host;
                }
                if ("getService".equals(name)) {
                    @SuppressWarnings("unchecked")
                    Class<? extends IGridNodeService> serviceClass = (Class<? extends IGridNodeService>) args[0];
                    return serviceClass == PatternContainer.class ? registeredContainer : null;
                }
                if ("isOnline".equals(name) || "isActive".equals(name)) {
                    return true;
                }
                if ("grid".equals(name)) {
                    return grid;
                }
                if ("equals".equals(name)) {
                    return proxy == args[0];
                }
                if ("hashCode".equals(name)) {
                    return System.identityHashCode(proxy);
                }
                return null;
            }
        );

        directory.addNode(gridNode, null);
        assertEquals(List.of(registeredContainer), directory.getActiveProviders());
        assertTrue(directory.isSelectableActiveProvider(registeredContainer));
    }
}
