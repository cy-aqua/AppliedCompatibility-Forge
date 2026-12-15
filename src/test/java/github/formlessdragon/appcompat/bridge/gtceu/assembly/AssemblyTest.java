package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.*;
import appeng.api.storage.channels.*;
import appeng.api.storage.data.*;
import appeng.fluids.util.AEFluidStack;
import appeng.util.item.AEItemStack;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.multiblock.*;
import gregtech.api.metatileentity.registry.MTEManager;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.*;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.stack.*;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fluids.*;
import net.minecraftforge.items.IItemHandlerModifiable;
import org.junit.jupiter.api.*;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AssemblyTest {
    private static Object previousSide;

    @AfterAll static void cleanup() throws Exception {
        var field = net.minecraftforge.fml.common.FMLCommonHandler.class.getDeclaredField("sidedDelegate");
        field.setAccessible(true);
        field.set(net.minecraftforge.fml.common.FMLCommonHandler.instance(), previousSide);
    }

    @BeforeAll static void init() throws Exception {
        var field = net.minecraftforge.fml.common.FMLCommonHandler.class.getDeclaredField("sidedDelegate");
        field.setAccessible(true);
        previousSide = field.get(net.minecraftforge.fml.common.FMLCommonHandler.instance());
        if (previousSide == null) field.set(net.minecraftforge.fml.common.FMLCommonHandler.instance(),
            java.lang.reflect.Proxy.newProxyInstance(AssemblyTest.class.getClassLoader(),
                new Class<?>[]{net.minecraftforge.fml.common.IFMLSidedHandler.class},
                (proxy, method, args) -> method.getName().equals("getSide") ? net.minecraftforge.fml.relauncher.Side.SERVER
                    : method.getReturnType() == boolean.class ? false : null));
        Bootstrap.register();
        ae2.core.AEConfig.init();
        GregTechAPI.mteManager = MTEManager.getInstance();
    }

    @Test
    void networkLabelsWithoutClientI18n() throws Exception {
        var location = MEAssembly.class.getProtectionDomain().getCodeSource().getLocation();
        try (var server = new java.net.URLClassLoader(new java.net.URL[]{location}, getClass().getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.equals("net.minecraft.client.resources.I18n")) throw new ClassNotFoundException(name);
                if (!name.startsWith(AssemblyTest.class.getPackageName() + ".")) return super.loadClass(name, resolve);
                Class<?> type = findLoadedClass(name);
                if (type == null) type = findClass(name);
                if (resolve) resolveClass(type);
                return type;
            }
        }) {
            assertThrows(ClassNotFoundException.class, () -> server.loadClass("net.minecraft.client.resources.I18n"));
            var status = server.loadClass(MEAssembly.class.getName()).getDeclaredMethod("networkStatus");
            status.setAccessible(true);
            for (var machine : List.of(MetaTileEntityMEInputAssembly.class, MetaTileEntityMEOutputAssembly.class)) {
                var type = server.loadClass(machine.getName());
                var instance = type.getConstructor(ResourceLocation.class)
                    .newInstance(new ResourceLocation("gregtech:test_label"));
                assertEquals("gregtech.gui.me_network.offline", status.invoke(instance));
                try (var bytes = type.getResourceAsStream(type.getSimpleName() + ".class")) {
                    assertFalse(new String(bytes.readAllBytes(), java.nio.charset.StandardCharsets.ISO_8859_1)
                        .contains("net/minecraft/client/resources/I18n"));
                }
            }
        }
    }

    private static FluidStack water(int amount, String grade) {
        FluidStack stack = new FluidStack(FluidRegistry.WATER, amount);
        stack.tag = new NBTTagCompound();
        stack.tag.setString("grade", grade);
        return stack;
    }

    private static InputBuffer input() {
        var items = new ExportOnlyAEItemSlot[16];
        var tanks = new ExportOnlyAEFluidSlot[16];
        for (int i = 0; i < 16; i++) {
            items[i] = new ExportOnlyAEItemSlot();
            items[i].setTrigger(ignored -> {});
            tanks[i] = new MetaTileEntityMEInputAssembly.TaggedTank(null);
        }
        return new InputBuffer(items, tanks);
    }

    @Test void stockAndLegacySticks() {
        InputBuffer a = input();
        a.items[15].setConfig(WrappedItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, Integer.MAX_VALUE)));
        a.items[15].setStock(WrappedItemStack.fromItemStack(new ItemStack(Items.GOLD_INGOT, 256)));
        a.fluids[0].setConfig(WrappedFluidStack.fromFluidStack(water(8000, "A")));
        a.fluids[0].setStock(WrappedFluidStack.fromFluidStack(water(7000, "B")));
        InputBuffer b = input();
        assertEquals(17, b.read(a.write(false, 17), false, -1));
        assertEquals(Integer.MAX_VALUE, b.items[15].getConfig().getStackSize());
        assertEquals(256, b.items[15].getStock().getStackSize());
        assertEquals("B", b.fluids[0].drain(1500, true).tag.getString("grade"));
        assertEquals(5500, b.fluids[0].getFluidAmount());
        NBTTagCompound legacy = a.write(true, 6);
        legacy.removeTag("MEInputBus");
        b.fluids[0].setConfig(null);
        assertEquals(17, b.read(legacy, true, 17));
        assertEquals("A", b.fluids[0].getConfig().getFluidStack().tag.getString("grade"));
        assertEquals(Integer.MAX_VALUE, b.items[15].getConfig().getStackSize());
        legacy = a.write(false, 6);
        legacy.removeTag("MEInputHatch");
        legacy.getCompoundTag("MEInputBus").getCompoundTag("ConfigStacks")
            .setTag("15", new ItemStack(Items.DIAMOND, 3).serializeNBT());
        b.items[15].extractItem(0, 128, false);
        assertEquals(6, b.read(legacy, true, 17));
        assertEquals(3, b.items[15].getConfig().getStackSize());
        assertEquals(128, b.items[15].getStock().getStackSize());
        assertEquals(8000, b.fluids[0].getConfig().getStackSize());
        assertNull(InputBuffer.item(new NBTTagCompound()));
        NBTTagCompound unknown = water(50, "A").writeToNBT(new NBTTagCompound());
        unknown.setString("FluidName", "missing_fluid_ac");
        assertNull(InputBuffer.fluid(unknown));
        NBTTagCompound missing = new ItemStack(Items.APPLE).serializeNBT();
        missing.setString("id", "missing:ac_unavailable");
        assertNull(InputBuffer.item(missing));
        b.read(new NBTTagCompound(), false, -1);
        assertNull(b.items[15].getStock());
        assertNull(b.fluids[0].getConfig());
    }

    @Test void outputRoundTrip() {
        OutputBuffer a = new OutputBuffer();
        var item = AEItemStack.fromItemStack(new ItemStack(Items.DIAMOND));
        item.setStackSize(Long.MAX_VALUE);
        assertTrue(OutputBuffer.accept(a.items, item, false));
        assertTrue(a.items.isEmpty());
        assertTrue(OutputBuffer.accept(a.items, item, true));
        assertFalse(OutputBuffer.accept(a.items, item, true));
        for (int i = 0; i < 180; i++) {
            var fluid = AEFluidStack.fromFluidStack(water(1, "grade" + i));
            fluid.setStackSize(5000000000L + i);
            assertTrue(OutputBuffer.accept(a.fluids, fluid, true));
        }
        NBTTagCompound tag = new NBTTagCompound();
        a.save(tag);
        OutputBuffer b = new OutputBuffer();
        b.restore(tag);
        b.restore(tag);
        assertEquals(Long.MAX_VALUE, b.items.findPrecise(item).getStackSize());
        assertEquals(180, b.fluids.size());
        assertEquals(5000000179L, b.fluids.findPrecise(AEFluidStack.fromFluidStack(water(1, "grade179"))).getStackSize());
        b.restore(new NBTTagCompound());
        assertTrue(b.items.isEmpty());
        assertTrue(b.fluids.isEmpty());
    }

    @Test void rejectionPartialAndPersistence() {
        IMEMonitor<IAEItemStack> monitor = new IMEMonitor<>() {
            public IAEItemStack extractItems(IAEItemStack stack, Actionable mode, IActionSource source) { return null; }
            public IAEItemStack injectItems(IAEItemStack stack, Actionable mode, IActionSource source) {
                return stack.setStackSize(Math.min(128, stack.getStackSize()));
            }
            public IItemList<IAEItemStack> getStorageList() { throw new AssertionError(); }
        };
        var a = input();
        var slot = a.items[0];
        slot.setStock(WrappedItemStack.fromItemStack(new ItemStack(Items.DIAMOND, 512)));
        InputBuffer.balance(slot, monitor, null);
        assertEquals(128, slot.getStock().getStackSize());
        InputBuffer.balance(slot, monitor, null);
        assertEquals(128, slot.getStock().getStackSize());
        slot.setConfig(WrappedItemStack.fromItemStack(new ItemStack(Items.DIAMOND, 500)));
        InputBuffer.balance(slot, monitor, null);
        assertEquals(128, slot.getStock().getStackSize());
        OutputBuffer out = new OutputBuffer();
        out.items.add(AEItemStack.fromItemStack(new ItemStack(Items.DIAMOND, 512)));
        int[] dirty = {0};
        for (int i = 0; i < 2; i++) OutputBuffer.flush(out.items, monitor, null, () -> dirty[0]++);
        assertEquals(1, dirty[0]);
        NBTTagCompound saved = new NBTTagCompound();
        out.save(saved);
        out.restore(saved);
        assertEquals(128, out.items.getFirstItem().getStackSize());
    }

    @Test void abilitiesAndChannels() {
        var in = new MetaTileEntityMEInputAssembly(new ResourceLocation("gregtech:test_in"));
        var out = new MetaTileEntityMEOutputAssembly(new ResourceLocation("gregtech:test_out"));
        assertEquals(List.of(MultiblockAbility.IMPORT_ITEMS, MultiblockAbility.IMPORT_FLUIDS), in.getAbilities());
        assertEquals(List.of(MultiblockAbility.EXPORT_ITEMS, MultiblockAbility.EXPORT_FLUIDS), out.getAbilities());
        for (MEAssembly machine : List.of(in, out)) {
            for (var ability : machine.getAbilities()) {
                var instances = new AbilityInstances(ability);
                machine.registerAbilities(instances);
                assertEquals(ability == MultiblockAbility.IMPORT_FLUIDS ? 16 : 1, instances.size());
                if (ability == MultiblockAbility.IMPORT_ITEMS)
                    assertEquals(18, ((IItemHandlerModifiable)instances.get(0)).getSlots());
            }
            var grid = new Grid();
            machine.sync(grid);
            assertEquals(1, grid.items);
            assertEquals(1, grid.fluids);
        }
    }

    static class Grid implements IStorageGrid {
        int items, fluids;
        public <T extends IAEStack<T>> IMEMonitor<T> getInventory(IStorageChannel<T> channel) {
            if (channel instanceof IItemStorageChannel) items++;
            if (channel instanceof IFluidStorageChannel) fluids++;
            return null;
        }
        public <T extends IAEStack<T>> void postAlterationOfStoredItems(IStorageChannel<T> c, Iterable<T> i, IActionSource s) {}
    }

    @Test void actualHostReusesProxyAndDropKeepsBothBuffers() throws Exception {
        var machine = new MetaTileEntityMEOutputAssembly(new ResourceLocation("gregtech:test_proxy"));
        Class<?> holderType = Class.forName("gregtech.api.metatileentity.MetaTileEntityHolder");
        Object holder = holderType.getConstructor().newInstance();
        var attach = holderType.getDeclaredMethod("setRawMetaTileEntity", gregtech.api.metatileentity.MetaTileEntity.class);
        attach.setAccessible(true);
        attach.invoke(holder, machine);
        var proxy = machine.getProxy();
        assertNotNull(proxy);
        assertSame(proxy, machine.getProxy());
        assertSame(proxy, holderType.getMethod("getProxy").invoke(holder));
        var grid = new Grid();
        machine.sync(grid);
        assertEquals(1, grid.items);
        assertEquals(1, grid.fluids);
        var items = new AbilityInstances(MultiblockAbility.EXPORT_ITEMS);
        var tanks = new AbilityInstances(MultiblockAbility.EXPORT_FLUIDS);
        machine.registerAbilities(items);
        machine.registerAbilities(tanks);
        var slot = (IItemHandlerModifiable)items.get(0);
        var tank = (IFluidTank)tanks.get(0);
        for (boolean simulate : new boolean[]{true, false}) {
            assertTrue(slot.insertItem(0, new ItemStack(Items.DIAMOND, 200), simulate).isEmpty());
            assertEquals(8000, tank.fill(water(8000, "A"), !simulate));
        }
        assertTrue(slot.extractItem(0, 1, false).isEmpty());
        assertNull(tank.drain(1000, true));
        NBTTagCompound drop = new NBTTagCompound();
        machine.writeItemStackData(drop);
        var placed = (MetaTileEntityMEOutputAssembly)machine.createMetaTileEntity(null);
        placed.initFromItemStackData(drop);
        assertEquals(200, placed.buffer.items.getFirstItem().getStackSize());
        assertEquals(8000, placed.buffer.fluids.getFirstItem().getStackSize());
    }

    @Test void assemblyLabelsAndIcons() throws Exception {
        assertEquals("1,000L", AssemblyLayout.quantity(1000, true));
        for (String language : List.of("zh_cn", "en_us")) {
            try (var input = getClass().getResourceAsStream("/assets/appcompat/lang/" + language + ".lang")) {
                String text = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertFalse(text.startsWith("\uFEFF"));
                assertFalse(text.contains("  "));
                for (String line : text.split("\n")) {
                    if (!line.startsWith("ac.me.")) continue;
                    String value = String.format(line.substring(line.indexOf('=') + 1), 1000);
                    if (language.equals("zh_cn")) assertFalse(value.contains(" "), line);
                }
            }
        }
        for (String type : List.of("item", "fluid")) {
            try (var input = getClass().getResourceAsStream("/assets/appcompat/textures/gui/reset_" + type + ".png")) {
                var icon = javax.imageio.ImageIO.read(input);
                assertEquals(18, icon.getWidth());
                assertEquals(18, icon.getHeight());
                assertEquals(type.equals("item") ? 0xff5a3a12 : 0xff12384f, icon.getRGB(3, 8));
                assertEquals(0, icon.getRGB(0, 0));
            }
        }
    }

    @Test void shiftRightActionClearsSavedCircuit() throws Exception {
        var machine = new MetaTileEntityMEInputAssembly(new ResourceLocation("gregtech:test_circuit"));
        var slot = machine.circuitSlot();
        assertInstanceOf(gregtech.api.gui.widgets.GhostCircuitSlotWidget.class, slot);
        // Seed the value without constructing a circuit item before GT item registration.
        var handler = MetaTileEntityMEInputAssembly.class.getDeclaredField("circuit");
        handler.setAccessible(true);
        var value = handler.getType().getDeclaredField("circuitValue");
        value.setAccessible(true);
        value.setInt(handler.get(machine), 12);
        var data = new NBTTagCompound();
        machine.save(data);
        assertEquals(12, data.getCompoundTag("Inputs").getCompoundTag("MEInputBus").getByte("GhostCircuit"));
        slot.handleClientAction(2, new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.EMPTY_BUFFER));
        machine.save(data);
        assertEquals(-1, data.getCompoundTag("Inputs").getCompoundTag("MEInputBus").getByte("GhostCircuit"));
    }

    @Test void realConfigGroupsAndInputDrop() {
        var in = new MetaTileEntityMEInputAssembly(new ResourceLocation("gregtech:test_gui"));
        var items = new InputWidgets.Items(in);
        var fluids = new InputWidgets.Fluids(in);
        for (var group : List.of(items, fluids)) {
            assertEquals(18, group.widgets.size());
            assertEquals(72, group.getSize().height);
            assertEquals(138, group.widgets.get(16).getPosition().x);
            assertEquals(84, group.widgets.get(16).getPosition().y);
        }
        in.buffer.items[0].setStock(WrappedItemStack.fromItemStack(new ItemStack(Items.DIAMOND, 255)));
        in.buffer.fluids[1].setConfig(WrappedFluidStack.fromFluidStack(water(1500, "C")));
        in.getImportItems().insertItem(17, new ItemStack(Items.APPLE, 3), false);
        NBTTagCompound drop = new NBTTagCompound();
        in.writeItemStackData(drop);
        var placed = (MetaTileEntityMEInputAssembly)in.createMetaTileEntity(null);
        placed.initFromItemStackData(drop);
        assertEquals(255, placed.buffer.items[0].getStock().getStackSize());
        assertEquals("C", placed.buffer.fluids[1].getConfig().getFluidStack().tag.getString("grade"));
        assertEquals(3, placed.getImportItems().getStackInSlot(17).getCount());
    }

    @Test void scrollWindowsAreIndependent() {
        OutputBuffer buffer = new OutputBuffer();
        for (int i = 0; i < 12; i++) buffer.fluids.add(AEFluidStack.fromFluidStack(water(1, "g" + i)));
        OutputColumn items = new OutputColumn(buffer, false);
        OutputColumn fluids = new OutputColumn(buffer, true);
        var packet = new net.minecraft.network.PacketBuffer(io.netty.buffer.Unpooled.buffer());
        try {
            fluids.detectAndSendChanges();
            fluids.handleClientAction(1, packet.writeVarInt(99));
            assertEquals(8, fluids.offset());
            assertEquals(0, items.offset());
        } finally {
            packet.release();
        }
    }

    @Test void geometryAndAmounts() {
        assertEquals(7, AssemblyLayout.column(false));
        assertEquals(169, AssemblyLayout.column(true) + AssemblyLayout.COLUMN);
        assertEquals(6, AssemblyLayout.column(true) - AssemblyLayout.column(false) - AssemblyLayout.COLUMN);
        assertEquals(70, AssemblyLayout.thumb(4));
        assertEquals(8, AssemblyLayout.thumb(Integer.MAX_VALUE));
        assertEquals(0, AssemblyLayout.clamp(9, 3));
        assertEquals(6, AssemblyLayout.clamp(9, 10));
        assertEquals("12.5k", AssemblyLayout.amount(12480, false, 42, s -> s.length() * 6));
        assertEquals("4 B", AssemblyLayout.amount(4000, true, 42, s -> s.length() * 6));
        assertEquals("9.22E", AssemblyLayout.amount(Long.MAX_VALUE, false, 42, s -> s.length() * 6));
    }
}
