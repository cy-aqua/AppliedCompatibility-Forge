package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.crafting.IPatternDetails;
import ae2.api.crafting.IPatternDetailsDecoder;
import ae2.api.crafting.PatternDetailsHelper;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import ae2.crafting.pattern.AEProcessingPattern;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingProviderHelper;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.fluids.util.AEFluidStack;
import appeng.fluids.util.FluidList;
import appeng.util.item.AEItemStack;
import gregtech.common.inventory.appeng.SerializableFluidList;
import gregtech.common.inventory.appeng.SerializableItemList;
import net.minecraft.init.Bootstrap;
import net.minecraft.init.Items;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * Verifies {@link PatternSlotInspector} across empty slots, {@link ItemStack#EMPTY} placeholders,
 * bound mirrors, shared controllers, stale invalid controllers, and multi-controller notifications.
 */
class PatternGuardLogicTest {

    @BeforeAll
    static void bootstrap() {
        Bootstrap.register();
        PatternDetailsHelper.registerDecoder(new IPatternDetailsDecoder() {
            @Override
            public boolean isEncodedPattern(ItemStack stack) {
                return stack.getItem() == Items.PAPER;
            }

            @Override
            public IPatternDetails decodePattern(AEItemKey key, net.minecraft.world.World world) {
                return key.getItem() == Items.PAPER && key.getReadOnlyStack().hasTagCompound()
                    ? new AEProcessingPattern(key) : null;
            }
        });
    }

    public static final class FakeSlot {
        final List<ItemStack> items = new ArrayList<>();
        final List<FluidStack> fluids = new ArrayList<>();

        public List<ItemStack> getItemInventory() {
            return items;
        }

        public List<FluidStack> getFluidInventory() {
            return fluids;
        }
    }

    public static final class FakeController {
        boolean valid = true;
        boolean formed = true;
        boolean working = true;
        int notifications;
        final FakeWorkable workable = new FakeWorkable();

        public boolean isValid() {
            return valid;
        }

        public boolean isStructureFormed() {
            return formed;
        }

        public boolean isWorkingEnabled() {
            return working;
        }

        public FakeWorkable getRecipeMapWorkable() {
            return workable;
        }

        public void addNotifiedInput(Object input) {
            notifications++;
        }
    }

    public static final class FakeWorkable {
        int cacheClears;
        boolean invalidInputsForRecipes = true;
        final List<Object> invalidatedInputList = new ArrayList<>();
        Object previousRecipe = new Object();
        boolean active;

        public boolean isActive() {
            return active;
        }

        public void clearInventoryRecipeCache() {
            cacheClears++;
        }
    }

    public static final class PlainGtWorkable {
        boolean invalidInputsForRecipes = true;
        final List<Object> invalidatedInputList = new ArrayList<>();
        Object previousRecipe = new Object();
        boolean active;

        public boolean isActive() {
            return active;
        }
    }

    public static final class PlainGtController {
        boolean valid = true;
        int notifications;
        final PlainGtWorkable workable = new PlainGtWorkable();

        public boolean isValid() {
            return valid;
        }

        public PlainGtWorkable getRecipeMapWorkable() {
            return workable;
        }

        public void addNotifiedInput(Object input) {
            notifications++;
        }
    }

    public static final class FakeMirror implements SharedControllerAccess {
        final SharedControllerTracker tracker = new SharedControllerTracker();
        Object master;
        Object controller;
        final Object importItems = new Object();

        @Override
        public SharedControllerTracker appcompat$trackers() {
            return tracker;
        }

        @Override
        public boolean appcompat$detachKeepingOthers(Object leaving) {
            return false;
        }

        public Object getMaster() {
            return master;
        }

        public Object getController() {
            return controller;
        }
    }

    public static final class FakeHatch implements SharedControllerAccess {
        final FakeSlot[] internalInventory = new FakeSlot[] { new FakeSlot() };
        final SharedControllerTracker tracker = new SharedControllerTracker();
        final List<FakeMirror> mirrors = new ArrayList<>();
        Object controller;
        final Object importItems = new Object();

        @Override
        public SharedControllerTracker appcompat$trackers() {
            return tracker;
        }

        @Override
        public boolean appcompat$detachKeepingOthers(Object leaving) {
            return false;
        }

        public Object getController() {
            return controller;
        }

        public List<FakeMirror> getMirrors() {
            return mirrors;
        }
    }

    @Test
    void emptyPlaceholdersDoNotWakeHatchOrMirror() {
        var hatch = new FakeHatch();
        var mirror = new FakeMirror();
        mirror.master = hatch;

        hatch.internalInventory[0].items.add(ItemStack.EMPTY);
        hatch.internalInventory[0].fluids.add(new FluidStack(FluidRegistry.WATER, 0));
        Assertions.assertFalse(PatternSlotInspector.anySlotHoldsMaterial(hatch));
        Assertions.assertFalse(PatternSlotInspector.mirrorMasterHoldsMaterial(mirror));

        hatch.internalInventory[0].items.add(new ItemStack(Items.IRON_INGOT, 4));
        Assertions.assertTrue(PatternSlotInspector.anySlotHoldsMaterial(hatch));
        Assertions.assertTrue(PatternSlotInspector.mirrorMasterHoldsMaterial(mirror));
    }

    @Test
    void pushGateIgnoresInvalidControllersAndCountsMirrorSharedControllers() {
        var hatch = new FakeHatch();
        var stale = new FakeController();
        stale.valid = false;
        stale.formed = false;
        stale.working = false;

        hatch.controller = stale;
        hatch.tracker.attach(stale);

        // Only a stale invalid controller -> treated as 0 valid controllers, so pushes are not falsely blocked.
        int[] staleOnly = PatternSlotInspector.countControllers(hatch);
        Assertions.assertEquals(0, staleOnly[0]);
        Assertions.assertEquals(0, staleOnly[1]);
        Assertions.assertTrue(PushGatePolicy.allowsPush(staleOnly[0], staleOnly[1]));

        // Hatch controller stopped, mirror's primary controller stopped, but mirror's second shared controller is ready!
        var stoppedA = new FakeController();
        stoppedA.working = false;
        var stoppedB = new FakeController();
        stoppedB.working = false;
        var runningC = new FakeController();

        hatch.controller = stoppedA;
        hatch.tracker.attach(stoppedA);

        var mirror = new FakeMirror();
        mirror.master = hatch;
        mirror.controller = stoppedB;
        mirror.tracker.attach(stoppedB);
        mirror.tracker.attach(runningC);
        hatch.mirrors.add(mirror);

        int[] counts = PatternSlotInspector.countControllers(hatch);
        Assertions.assertEquals(3, counts[0]);
        Assertions.assertEquals(1, counts[1]);
        Assertions.assertTrue(PushGatePolicy.allowsPush(counts[0], counts[1]));

        runningC.working = false;
        int[] allStopped = PatternSlotInspector.countControllers(hatch);
        Assertions.assertEquals(3, allStopped[0]);
        Assertions.assertEquals(0, allStopped[1]);
        Assertions.assertFalse(PushGatePolicy.allowsPush(allStopped[0], allStopped[1]));
    }

    @Test
    void sharedPatternHatchNotifiesAllOtherValidControllers() {
        var hatch = new FakeHatch();
        var primary = new FakeController();
        var secondary = new FakeController();
        secondary.workable.invalidatedInputList.add(new Object());
        var activeController = new FakeController();
        activeController.workable.active = true;
        Object activeRecipe = activeController.workable.previousRecipe;
        var plainGt = new PlainGtController();
        plainGt.workable.invalidatedInputList.add(new Object());
        var invalid = new FakeController();
        invalid.valid = false;

        hatch.controller = primary;
        hatch.tracker.attach(primary);
        hatch.tracker.attach(secondary);
        hatch.tracker.attach(activeController);
        hatch.tracker.attach(plainGt);
        hatch.tracker.attach(invalid);

        PatternSlotInspector.notifyTrackedControllers(hatch, true);

        Assertions.assertEquals(0, primary.notifications, "primary is notified by vanilla GTLite");
        Assertions.assertEquals(1, secondary.notifications);
        Assertions.assertEquals(1, secondary.workable.cacheClears);
        Assertions.assertFalse(secondary.workable.invalidInputsForRecipes);
        Assertions.assertTrue(secondary.workable.invalidatedInputList.isEmpty());
        Assertions.assertNull(secondary.workable.previousRecipe);

        // Active controller clears invalidInputsForRecipes without discarding its running recipe.
        Assertions.assertEquals(1, activeController.notifications);
        Assertions.assertFalse(activeController.workable.invalidInputsForRecipes);
        Assertions.assertSame(activeRecipe, activeController.workable.previousRecipe);

        // Plain GTCEu recipe logic without GTLite's clearInventoryRecipeCache still refreshes cleanly.
        Assertions.assertEquals(1, plainGt.notifications);
        Assertions.assertFalse(plainGt.workable.invalidInputsForRecipes);
        Assertions.assertTrue(plainGt.workable.invalidatedInputList.isEmpty());
        Assertions.assertNull(plainGt.workable.previousRecipe);

        Assertions.assertEquals(0, invalid.notifications);
    }

    @Test
    void serializableFluidListAcceptsZeroSeedAndDrainsCleanly() {
        var tag = new NBTTagCompound();
        tag.setString("purity", "high");
        AEFluidStack zeroWater = AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 0, tag));
        Assertions.assertNotNull(zeroWater);
        Assertions.assertEquals(0L, zeroWater.getStackSize());
        Assertions.assertFalse(zeroWater.isMeaningful());
        Assertions.assertEquals(FluidRegistry.WATER, zeroWater.getFluid());
        Assertions.assertEquals("high", zeroWater.getFluidStack().tag.getString("purity"));
        Assertions.assertNull(AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, -1)));

        var buffer = new SerializableFluidList();
        buffer.add(AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 1000)));
        buffer.add(AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 500, tag)));
        Assertions.assertFalse(buffer.isEmpty());

        IAEFluidStack stored = buffer.getFirstItem();
        Assertions.assertNotNull(stored);
        Assertions.assertEquals(1500L, stored.getStackSize());

        stored.reset();
        Assertions.assertTrue(buffer.isEmpty());
        Assertions.assertFalse(buffer.iterator().hasNext());
        Assertions.assertEquals(0, buffer.serializeNBT().tagCount());
        Assertions.assertEquals(0, buffer.size());

        var fluidList = new FluidList();
        fluidList.add(null);
        fluidList.addStorage(AEFluidStack.fromFluidStack(new FluidStack(FluidRegistry.WATER, 250)));
        Assertions.assertFalse(fluidList.isEmpty());
        fluidList.getFirstItem().reset();
        Assertions.assertTrue(fluidList.isEmpty());
        Assertions.assertEquals(0, fluidList.size());
    }

    @Test
    void serializableItemListIgnoresNullAndDrainsWithoutReloadDupe() {
        var buffer = new SerializableItemList();
        buffer.add(null);
        buffer.addStorage(null);
        Assertions.assertTrue(buffer.isEmpty());

        buffer.add(AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, 32)));
        buffer.add(AEItemStack.fromItemStack(new ItemStack(Items.IRON_INGOT, 32)));
        Assertions.assertFalse(buffer.isEmpty());

        IAEItemStack stored = buffer.getFirstItem();
        Assertions.assertNotNull(stored);
        Assertions.assertEquals(64L, stored.getStackSize());

        stored.reset();
        Assertions.assertTrue(buffer.isEmpty());
        Assertions.assertFalse(buffer.iterator().hasNext());
        Assertions.assertEquals(0, buffer.serializeNBT().tagCount());
        Assertions.assertEquals(0, buffer.size());
    }

    private static ItemStack encodedProcessingPattern(ItemStack inputItem, long inputAmount,
                                                      ItemStack outputItem, long outputAmount) {
        var inEntry = new NBTTagCompound();
        inputItem.writeToNBT(inEntry);
        inEntry.setString("#t", "ae2:i");
        inEntry.setLong("#", inputAmount);

        var outEntry = new NBTTagCompound();
        outputItem.writeToNBT(outEntry);
        outEntry.setString("#t", "ae2:i");
        outEntry.setLong("#", outputAmount);

        var inputs = new NBTTagList();
        inputs.appendTag(inEntry);
        var outputs = new NBTTagList();
        outputs.appendTag(outEntry);

        var encoded = new NBTTagCompound();
        encoded.setTag("inputs", inputs);
        encoded.setTag("outputs", outputs);

        var root = new NBTTagCompound();
        root.setTag("encoded_processing_pattern", encoded);

        var stack = new ItemStack(Items.PAPER);
        stack.setTagCompound(root);
        return stack;
    }

    @Test
    void legacyCraftingProviderRejectsMergedMultiplierAndPreservesLargeItemCounts() {
        var itemPatternStack = encodedProcessingPattern(
            new ItemStack(Items.IRON_INGOT), 256L,
            new ItemStack(Items.GOLD_INGOT), 64L);
        var ironKey = AEItemKey.of(new ItemStack(Items.IRON_INGOT));

        var legacyDetails = LegacyPatternDetails.decode(itemPatternStack, null);
        Assertions.assertNotNull(legacyDetails);
        Assertions.assertEquals(256L, legacyDetails.getInputs()[0].getStackSize());

        final int[] pushes = { 0 };
        final ItemStack[] receivedItems = new ItemStack[1];
        ICraftingProvider fakeHatch = new ICraftingProvider() {
            @Override
            public void provideCrafting(ICraftingProviderHelper helper) {
                helper.addCraftingOption(this, legacyDetails);
            }

            @Override
            public boolean isBusy() {
                return false;
            }

            @Override
            public boolean pushPattern(ICraftingPatternDetails details, InventoryCrafting table) {
                Assertions.assertSame(legacyDetails, details);
                pushes[0]++;
                receivedItems[0] = table.getStackInSlot(0).copy();
                return true;
            }
        };

        var bridge = new LegacyCraftingProvider(() -> null, fakeHatch);
        var pattern = bridge.getAvailablePatterns().getFirst();

        // Merged push (multiplier > 1) must be rejected without calling legacy medium or double-scaling.
        var mergedItemHolder = new KeyCounter();
        mergedItemHolder.add(ironKey, 512L);
        Assertions.assertFalse(bridge.pushPattern(pattern, new KeyCounter[] { mergedItemHolder }, 2));
        Assertions.assertEquals(0, pushes[0]);
        Assertions.assertEquals(512L, mergedItemHolder.get(ironKey));

        // Normal push (multiplier == 1) delivers exact counts (>64 items) and clears holders.
        var itemHolder = new KeyCounter();
        itemHolder.add(ironKey, 256L);
        Assertions.assertTrue(bridge.pushPattern(pattern, new KeyCounter[] { itemHolder }, 1));
        Assertions.assertEquals(1, pushes[0]);
        Assertions.assertEquals(256, receivedItems[0].getCount());
        Assertions.assertEquals(0L, itemHolder.get(ironKey));
    }
}
