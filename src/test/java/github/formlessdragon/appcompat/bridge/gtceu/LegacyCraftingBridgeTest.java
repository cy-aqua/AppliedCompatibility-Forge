package github.formlessdragon.appcompat.bridge.gtceu;
import ae2.api.crafting.*;
import ae2.api.stacks.*;
import ae2.crafting.pattern.AEProcessingPattern;
import appeng.api.networking.crafting.*;
import com.glodblock.github.common.item.fake.*;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraftforge.fluids.*;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class LegacyCraftingBridgeTest {
    static Object previousSide;
    @BeforeAll static void init() throws Exception {
        var field = net.minecraftforge.fml.common.FMLCommonHandler.class.getDeclaredField("sidedDelegate");
        field.setAccessible(true);
        previousSide = field.get(net.minecraftforge.fml.common.FMLCommonHandler.instance());
        field.set(net.minecraftforge.fml.common.FMLCommonHandler.instance(), java.lang.reflect.Proxy.newProxyInstance(
            LegacyCraftingBridgeTest.class.getClassLoader(), new Class<?>[]{net.minecraftforge.fml.common.IFMLSidedHandler.class},
            (proxy, method, args) -> method.getName().equals("getSide") ? net.minecraftforge.fml.relauncher.Side.SERVER
                : method.getReturnType() == boolean.class ? false : null));
        Bootstrap.register();
        ae2.core.AEConfig.init();
        PatternDetailsHelper.registerDecoder(new IPatternDetailsDecoder() {
            public boolean isEncodedPattern(ItemStack stack) { return stack.getItem() == Items.PAPER; }
            public IPatternDetails decodePattern(AEItemKey key, net.minecraft.world.World world) {
                return key.getItem() == Items.PAPER && key.getReadOnlyStack().hasTagCompound()
                    ? new AEProcessingPattern(key) : null;
            }
        });
    }
    @AfterAll static void restoreSide() throws Exception {
        var field = net.minecraftforge.fml.common.FMLCommonHandler.class.getDeclaredField("sidedDelegate");
        field.setAccessible(true); field.set(net.minecraftforge.fml.common.FMLCommonHandler.instance(), previousSide);
    }
    @Test void holderCapabilityIsAttachedWithoutCreatingAProxyAndDelegatesCableType() {
        var tile = new gregtech.api.metatileentity.MetaTileEntityHolder();
        var event = new net.minecraftforge.event.AttachCapabilitiesEvent<net.minecraft.tileentity.TileEntity>(
            net.minecraft.tileentity.TileEntity.class, tile);
        GtceuHostCapabilities.attach(event);
        assertEquals(1, event.getCapabilities().size()); assertEquals(0, tile.proxyQueries);
        // Capability injection is performed by Forge in production; the attached adapter is also tested directly here.
        var adapter = new GtceuInWorldGridNodeHostAdapter(tile);
        assertEquals(ae2.api.util.AECableType.SMART, adapter.getCableConnectionType(net.minecraft.util.EnumFacing.NORTH));
        assertEquals(ae2.api.util.AECableType.NONE, adapter.getCableConnectionType(net.minecraft.util.EnumFacing.SOUTH));
        assertNull(adapter.getGridNode(net.minecraft.util.EnumFacing.NORTH)); assertEquals(1, tile.proxyQueries);
        var unrelated = new net.minecraftforge.event.AttachCapabilitiesEvent<net.minecraft.tileentity.TileEntity>(
            net.minecraft.tileentity.TileEntity.class, new net.minecraft.tileentity.TileEntity() { });
        GtceuHostCapabilities.attach(unrelated); assertTrue(unrelated.getCapabilities().isEmpty());
    }
    static ItemStack pattern(boolean fluid) {
        var stack = new ItemStack(Items.PAPER);
        var key = fluid ? AEFluidKey.of(FluidRegistry.WATER) : AEItemKey.of(new ItemStack(Items.IRON_INGOT));
        AEProcessingPattern.encode(stack, List.of(new GenericStack(key, 7)),
            List.of(new GenericStack(AEItemKey.of(new ItemStack(Items.GOLD_INGOT)), 2)));
        return stack;
    }
    @Test void sparseAndCondensedAmountsArePreserved() {
        var details = LegacyPatternDetails.decode(pattern(false), null);
        assertNotNull(details);
        assertEquals(7, details.getInputs()[0].getStackSize());
        assertEquals(7, details.getCondensedInputs()[0].getStackSize());
        assertEquals(2, details.getCondensedOutputs()[0].getStackSize());
        assertFalse(details.isCraftable());
        assertNull(LegacyPatternDetails.decode(new ItemStack(Items.APPLE), null));
    }
    @Test void fluidPacketsPreserveTagsAndAmounts() {
        var fluid = new FluidStack(FluidRegistry.WATER, 789);
        fluid.tag = new net.minecraft.nbt.NBTTagCompound(); fluid.tag.setString("test", "tagged");
        var packet = FakeFluids.packFluid2Packet(fluid);
        assertTrue(FakeFluids.isFluidFakeItem(packet));
        var decoded = (FluidStack) FakeItemRegister.getStack(packet);
        assertEquals(789, decoded.amount); assertEquals(fluid.tag, decoded.tag);
        assertFalse(FakeFluids.isFluidFakeItem(new ItemStack(Items.APPLE)));
        var details = LegacyPatternDetails.decode(pattern(true), null);
        assertEquals(7, ((FluidStack) FakeItemRegister.getStack(details.getInputs()[0].createItemStack())).amount);
    }
    static class Provider implements ICraftingProvider {
        final ICraftingPatternDetails details;
        boolean accept; int pushes; ItemStack received;
        Provider(boolean fluid) { details = LegacyPatternDetails.decode(pattern(fluid), null); }
        public void provideCrafting(ICraftingProviderHelper helper) { helper.addCraftingOption(this, details); }
        public boolean isBusy() { return false; }
        public boolean pushPattern(ICraftingPatternDetails details, InventoryCrafting table) {
            assertSame(this.details, details); pushes++; received = table.getStackInSlot(0).copy(); return accept;
        }
    }
    @Test void failedPushKeepsInputsAndSuccessfulPushConsumesOnce() {
        var old = new Provider(false); var bridge = new LegacyCraftingProvider(() -> null, old);
        var pattern = bridge.getAvailablePatterns().getFirst(); var holder = new KeyCounter();
        var key = AEItemKey.of(new ItemStack(Items.IRON_INGOT)); holder.add(key, 7);
        assertFalse(bridge.pushPattern(pattern, new KeyCounter[]{holder}, 1)); assertEquals(7, holder.get(key));
        old.accept = true;
        // Refresh must keep a previously planned equal pattern executable.
        bridge.getAvailablePatterns();
        assertTrue(bridge.pushPattern(pattern, new KeyCounter[]{holder}, 1));
        assertEquals(0, holder.get(key)); assertEquals(7, old.received.getCount()); assertEquals(2, old.pushes);
    }
    @Test void mergedPushIsRejectedWithoutCallingLegacyMedium() {
        var old = new Provider(false); var bridge = new LegacyCraftingProvider(() -> null, old);
        var pattern = bridge.getAvailablePatterns().getFirst(); var holder = new KeyCounter();
        var key = AEItemKey.of(new ItemStack(Items.IRON_INGOT)); holder.add(key, 14);
        assertFalse(bridge.pushPattern(pattern, new KeyCounter[]{holder}, 2));
        assertEquals(14, holder.get(key)); assertEquals(0, old.pushes);
    }
    @Test void fluidPushUsesLegacyPacketAndClearsHolderAfterAcceptance() {
        var old = new Provider(true); old.accept = true; var bridge = new LegacyCraftingProvider(() -> null, old);
        var pattern = bridge.getAvailablePatterns().getFirst(); var holder = new KeyCounter();
        var key = AEFluidKey.of(FluidRegistry.WATER); holder.add(key, 7);
        assertTrue(bridge.pushPattern(pattern, new KeyCounter[]{holder}, 1));
        assertEquals(7, ((FluidStack) FakeItemRegister.getStack(old.received)).amount); assertEquals(0, holder.get(key));
    }
}
