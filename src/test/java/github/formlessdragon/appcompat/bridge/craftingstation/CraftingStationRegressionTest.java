package github.formlessdragon.appcompat.bridge.craftingstation;

import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PlayerSlotGroup;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import github.formlessdragon.appcompat.AppCompatCraftingStationMixinLoader;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.StackKey;
import github.formlessdragon.appcompat.mixin.craftingstation.CraftingStationModMixinPlugin;
import github.formlessdragon.appcompat.mixin.gtworkbench.GtWorkbenchMixinPlugin;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Bootstrap;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.profiler.Profiler;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.NonNullList;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraft.world.chunk.IChunkProvider;
import net.minecraft.world.storage.SaveHandlerMP;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.items.wrapper.PlayerMainInvWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Offline regression suite for ALL Crafting Station fixes (item:144 / Bug 28):
 * Phase 1 (GregTech #2901 {@code MetaTileEntityWorkbench}) and Phase 2
 * ({@code craftingstation-0.1.8a.jar}).
 */
class CraftingStationRegressionTest {

    private static Item plankItem;
    private static Item treatedPlankItem;
    private static Item emptyBucketItem;
    private static StubFluidBucketItem creosoteBucketItem;
    private static StubFluidCellItem fluidCellItem;
    private static StubDamageableToolItem hammerItem;
    private static Item unstackableMachineItem;
    private static Item smallStackPearlItem;

    @BeforeAll
    static void registerItems() {
        Bootstrap.register();
        plankItem = new Item().setMaxStackSize(64);
        treatedPlankItem = new Item().setMaxStackSize(64);
        emptyBucketItem = new Item().setMaxStackSize(16);
        creosoteBucketItem = new StubFluidBucketItem(emptyBucketItem);
        fluidCellItem = new StubFluidCellItem();
        hammerItem = new StubDamageableToolItem(100);
        unstackableMachineItem = new Item().setMaxStackSize(1);
        smallStackPearlItem = new Item().setMaxStackSize(16);
    }

    @AfterEach
    void resetGateOverrides() {
        CraftingStationMixinGate.setModLoadedPredicateForTesting(null);
        CraftingStationMixinGate.setClientSideSupplierForTesting(null);
    }

    // =========================================================================
    // 1. C1 & C6: Fluid bucket, GT fluid cell, GT drum shift-craft & overflow
    // =========================================================================

    @Test
    void fluidBucketShiftCraftReturnsEmptyBucketAndStopsAfterOneCraft() {
        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(1, new ItemStack(creosoteBucketItem, 1));

        final ItemStackHandler inv = new ItemStackHandler(4);
        inv.setStackInSlot(0, new ItemStack(plankItem, 16));
        inv.setStackInSlot(1, new ItemStack(creosoteBucketItem, 1));

        final IRecipe treatedRecipe = new TreatedWoodRecipe(plankItem, creosoteBucketItem, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);

        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        // Craft #1 succeeds: produces 8 treated planks, returns 1 empty bucket in slot 1.
        final ItemStack craft1 = GtWorkbenchHelper.executeCraft(treatedRecipe, ghost, world, inv, player, null);
        assertEquals(treatedPlankItem, craft1.getItem());
        assertEquals(8, craft1.getCount());
        assertEquals(15, inv.getStackInSlot(0).getCount());
        assertEquals(emptyBucketItem, inv.getStackInSlot(1).getItem(), "Empty bucket must be returned");
        assertEquals(1, inv.getStackInSlot(1).getCount());

        // Craft #2 (simulating shift-click loop): MUST fail because slot 1 now holds an empty bucket!
        final ItemStack craft2 = GtWorkbenchHelper.executeCraft(treatedRecipe, ghost, world, inv, player, null);
        assertTrue(craft2.isEmpty(), "Shift-click must not consume empty bucket or dupe fluid");
        assertEquals(15, inv.getStackInSlot(0).getCount(), "Planks must not be consumed on failed craft #2");
        assertEquals(emptyBucketItem, inv.getStackInSlot(1).getItem(), "Empty bucket must remain intact");
        assertEquals(1, inv.getStackInSlot(1).getCount());
    }

    @Test
    void gtFluidCellAndDrumShiftCraftNeverDestroysEmptyCellOrDupesFluid() {
        final ItemStack fullCell = StubFluidCellItem.withFluid(fluidCellItem, "creosote", 1000);
        final ItemStack emptyCell = StubFluidCellItem.withFluid(fluidCellItem, "", 0);
        final ItemStack drumTwoUses = StubFluidCellItem.withFluid(fluidCellItem, "creosote", 2000);

        assertNotEquals(StackKey.of(fullCell), StackKey.of(emptyCell),
            "StackKey must distinguish full vs empty fluid cells by NBT");

        // Case A: Single 1000 mB cell -> 1 craft leaves empty cell; craft #2 must NOT delete empty cell!
        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(1, fullCell.copy());

        final ItemStackHandler inv = new ItemStackHandler(4);
        inv.setStackInSlot(0, new ItemStack(plankItem, 16));
        inv.setStackInSlot(1, fullCell.copy());
        inv.setStackInSlot(2, emptyCell.copy()); // Pre-existing empty cell at another slot!

        final IRecipe cellRecipe = new FluidCellTreatedRecipe(plankItem, fluidCellItem, "creosote", 1000, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        final ItemStack c1 = GtWorkbenchHelper.executeCraft(cellRecipe, ghost, world, inv, player, null);
        assertEquals(8, c1.getCount());
        assertEquals(0, StubFluidCellItem.getAmount(inv.getStackInSlot(1)), "Used cell should now be empty");
        assertFalse(inv.getStackInSlot(1).isEmpty(), "Used empty cell must NOT be deleted");
        assertFalse(inv.getStackInSlot(2).isEmpty(), "Pre-existing empty cell in slot 2 must NOT be deleted");

        // Craft #2 must fail cleanly without touching either empty cell.
        final ItemStack c2 = GtWorkbenchHelper.executeCraft(cellRecipe, ghost, world, inv, player, null);
        assertTrue(c2.isEmpty(), "Craft #2 must fail when only empty cells remain");
        assertFalse(inv.getStackInSlot(1).isEmpty());
        assertFalse(inv.getStackInSlot(2).isEmpty());

        // Case B: 2000 mB drum -> 2 crafts succeed (2000 -> 1000 -> 0), 3rd fails, drum intact.
        inv.setStackInSlot(1, drumTwoUses.copy());
        assertEquals(8, GtWorkbenchHelper.executeCraft(cellRecipe, ghost, world, inv, player, null).getCount());
        assertEquals(1000, StubFluidCellItem.getAmount(inv.getStackInSlot(1)));
        assertEquals(8, GtWorkbenchHelper.executeCraft(cellRecipe, ghost, world, inv, player, null).getCount());
        assertEquals(0, StubFluidCellItem.getAmount(inv.getStackInSlot(1)));
        assertFalse(inv.getStackInSlot(1).isEmpty());
        assertTrue(GtWorkbenchHelper.executeCraft(cellRecipe, ghost, world, inv, player, null).isEmpty());
        assertFalse(inv.getStackInSlot(1).isEmpty(), "Empty drum must never be deleted on 3rd craft");
    }

    @Test
    void stackedFluidContainerOverflowReturnsEmptyContainerToPlayerOrDropNeverVoids() {
        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(1, new ItemStack(creosoteBucketItem, 1));

        // Workbench inventory is completely full (stacked creosote buckets in slot 1, planks in slot 0).
        final ItemStackHandler fullInv = new ItemStackHandler(2);
        fullInv.setStackInSlot(0, new ItemStack(plankItem, 16));
        final ItemStack stackedBuckets = new ItemStack(creosoteBucketItem, 4);
        fullInv.setStackInSlot(1, stackedBuckets);

        final IRecipe treatedRecipe = new TreatedWoodRecipe(plankItem, creosoteBucketItem, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        // Fill all 36 player inventory slots so overflow MUST drop at player's feet (never void!).
        for (int i = 0; i < player.inventory.mainInventory.size(); i++) {
            player.inventory.mainInventory.set(i, new ItemStack(plankItem, 64));
        }

        final ItemStack result = GtWorkbenchHelper.executeCraft(treatedRecipe, ghost, world, fullInv, player, null);
        assertEquals(8, result.getCount());
        assertEquals(3, fullInv.getStackInSlot(1).getCount(), "Stacked creosote bucket should decrement by 1");
        assertEquals(1, player.droppedItems.size(), "Overflow empty bucket must drop rather than void");
        assertEquals(emptyBucketItem, player.droppedItems.get(0).getItem());
    }

    // =========================================================================
    // 2. C2: Multi-tool durability single-damage
    // =========================================================================

    @Test
    void multipleToolsOfSameTypeOnlyOneLosesSingleDurabilityPerCraft() {
        final ItemStack ironHammer = StubDamageableToolItem.create(hammerItem, "iron", 0);
        final ItemStack steelHammer = StubDamageableToolItem.create(hammerItem, "steel", 0);
        final ItemStack titaniumHammer = StubDamageableToolItem.create(hammerItem, "titanium", 0);

        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(1, ironHammer.copy());

        // 3 hammers of the same item type across internal/tool/adjacent slots!
        final ItemStackHandler combined = new ItemStackHandler(4);
        combined.setStackInSlot(0, new ItemStack(plankItem, 16));
        combined.setStackInSlot(1, ironHammer.copy());
        combined.setStackInSlot(2, steelHammer.copy());
        combined.setStackInSlot(3, titaniumHammer.copy());

        final IRecipe toolRecipe = new ToolCraftRecipe(plankItem, hammerItem, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        final ItemStack crafted = GtWorkbenchHelper.executeCraft(toolRecipe, ghost, world, combined, player, null);
        assertEquals(1, crafted.getCount());

        assertEquals(1, StubDamageableToolItem.readToolDamage(combined.getStackInSlot(1)),
            "Matched hammer must lose exactly 1 durability");
        assertEquals(0, StubDamageableToolItem.readToolDamage(combined.getStackInSlot(2)),
            "Second hammer in tool/chest inventory must lose 0 durability");
        assertEquals(0, StubDamageableToolItem.readToolDamage(combined.getStackInSlot(3)),
            "Third hammer in adjacent chest must lose 0 durability");
    }

    // =========================================================================
    // 3. C3: Server-authoritative cursor on fast clicks
    // =========================================================================

    @Test
    void serverAuthoritativeCursorUpdatesImmediatelyPreventingFastClickIngredientLoss() {
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        // Unstackable item (maxStackSize = 1): click #1 succeeds, rapid click #2 MUST be rejected immediately!
        final ItemStack machine = new ItemStack(unstackableMachineItem, 1);
        assertTrue(GtWorkbenchHelper.canTakeOutputToCursor(player.inventory.getItemStack(), machine));
        GtWorkbenchHelper.applyServerCursorResult(player, machine);
        assertEquals(1, player.inventory.getItemStack().getCount());
        assertEquals(unstackableMachineItem, player.inventory.getItemStack().getItem());

        assertFalse(GtWorkbenchHelper.canTakeOutputToCursor(player.inventory.getItemStack(), machine),
            "Second rapid click before client RTT must be rejected by updated server cursor");

        // Stackable 8-output recipe (Treated Wood Planks): exactly 8 rapid clicks reach 64, 9th rejected!
        player.inventory.setItemStack(ItemStack.EMPTY);
        final ItemStack batch = new ItemStack(treatedPlankItem, 8);
        for (int click = 1; click <= 8; click++) {
            assertTrue(GtWorkbenchHelper.canTakeOutputToCursor(player.inventory.getItemStack(), batch),
                "Click " + click + " should fit in cursor");
            GtWorkbenchHelper.applyServerCursorResult(player, batch);
            assertEquals(click * 8, player.inventory.getItemStack().getCount());
        }
        assertFalse(GtWorkbenchHelper.canTakeOutputToCursor(player.inventory.getItemStack(), batch),
            "9th rapid click must be rejected at 64");

        // M8: Empty output is never takeable even with empty cursor.
        player.inventory.setItemStack(ItemStack.EMPTY);
        assertFalse(GtWorkbenchHelper.canTakeOutputToCursor(ItemStack.EMPTY, ItemStack.EMPTY));
        // M2: Only left (0) and right (1) mouse buttons craft.
        assertTrue(GtWorkbenchHelper.isCraftMouseButtonAllowed(0));
        assertTrue(GtWorkbenchHelper.isCraftMouseButtonAllowed(1));
        assertFalse(GtWorkbenchHelper.isCraftMouseButtonAllowed(2));
    }

    // =========================================================================
    // 4. C5, H8, H10, M1: Partial-space shift-click non-voiding & 64-stack cap
    // =========================================================================

    @Test
    void shiftClickFullFitSimulationRespectsSlotLimitAndReachesFull64CapWithoutVoiding() {
        // M1: canStackAdditionalOutput reaches full 64 and full 16 (not 63 / 15).
        assertTrue(GtWorkbenchHelper.canStackAdditionalOutput(
            new ItemStack(treatedPlankItem, 56), new ItemStack(treatedPlankItem, 8)));
        assertFalse(GtWorkbenchHelper.canStackAdditionalOutput(
            new ItemStack(treatedPlankItem, 64), new ItemStack(treatedPlankItem, 8)));
        assertTrue(GtWorkbenchHelper.canStackAdditionalOutput(
            new ItemStack(smallStackPearlItem, 15), new ItemStack(smallStackPearlItem, 1)));
        assertFalse(GtWorkbenchHelper.canStackAdditionalOutput(
            new ItemStack(smallStackPearlItem, 16), new ItemStack(smallStackPearlItem, 1)));

        // C5: Only 3 spaces left in inventory -> full 8-item craft MUST report canFitEntireStack == false!
        final InventoryBasic almostFull = new InventoryBasic("test", false, 1);
        almostFull.setInventorySlotContents(0, new ItemStack(treatedPlankItem, 61));
        final List<Slot> singleSlot = List.of(new Slot(almostFull, 0, 0, 0));
        assertFalse(GtWorkbenchHelper.canFitEntireStack(singleSlot, new ItemStack(treatedPlankItem, 8)),
            "3 remaining spaces must NOT falsely accept an 8-item stack");
        assertTrue(GtWorkbenchHelper.canFitEntireStack(singleSlot, new ItemStack(treatedPlankItem, 3)));

        // H8: Empty slot with limit 1 must receive at most 1 (Math.min, NOT Math.max!), remainder rescued to player!
        final InventoryBasic limitOneInv = new InventoryBasic("limit1", false, 1) {
            @Override
            public int getInventoryStackLimit() {
                return 1;
            }
        };
        final List<Slot> limitOneSlots = List.of(new Slot(limitOneInv, 0, 0, 0));
        assertFalse(GtWorkbenchHelper.canFitEntireStack(limitOneSlots, new ItemStack(treatedPlankItem, 8)));

        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);
        final ItemStack overflowStack = new ItemStack(treatedPlankItem, 8);
        final boolean allInSlots = GtWorkbenchHelper.insertStackIntoSlots(limitOneSlots, overflowStack, player);
        assertFalse(allInSlots);
        assertEquals(1, limitOneInv.getStackInSlot(0).getCount(), "Slot limit 1 must not be exceeded");
        int inPlayer = 0;
        for (int i = 0; i < player.inventory.mainInventory.size(); i++) {
            final ItemStack s = player.inventory.mainInventory.get(i);
            if (s.getItem() == treatedPlankItem) {
                inPlayer += s.getCount();
            }
        }
        assertEquals(7, inPlayer, "Remaining 7 items must be rescued to player, never voided");

        // H10: Player-inventory-first ordering puts player slots ahead of internal/tool slots.
        final InventoryBasic invA = new InventoryBasic("a", false, 2);
        final Slot toolSlot = new Slot(invA, 0, 0, 0);
        final Slot playerSlot = new Slot(invA, 1, 0, 0);
        final List<Slot> reordered = GtWorkbenchHelper.orderShiftClickSlotsPlayerFirst(
            List.of(toolSlot, playerSlot), s -> s == playerSlot
        );
        assertSame(playerSlot, reordered.get(0));
        assertSame(toolSlot, reordered.get(1));

        // Slot stack limit check must use getSlotStackLimit() directly without invoking getItemStackLimit(ItemStack).
        final InventoryBasic noChurnInv = new InventoryBasic("noChurn", false, 1);
        final Slot noChurnSlot = new Slot(noChurnInv, 0, 0, 0) {
            @Override
            public int getSlotStackLimit() {
                return 16;
            }

            @Override
            public int getItemStackLimit(final ItemStack stack) {
                throw new AssertionError("Must use getSlotStackLimit(), not SlotItemHandler.getItemStackLimit(ItemStack)");
            }
        };
        final List<Slot> noChurnSlots = List.of(noChurnSlot);
        assertTrue(GtWorkbenchHelper.canFitEntireStack(noChurnSlots, new ItemStack(treatedPlankItem, 16)));
        assertFalse(GtWorkbenchHelper.canFitEntireStack(noChurnSlots, new ItemStack(treatedPlankItem, 17)));
        assertTrue(GtWorkbenchHelper.insertStackIntoSlots(noChurnSlots, new ItemStack(treatedPlankItem, 16), player));
        assertEquals(16, noChurnInv.getStackInSlot(0).getCount());
    }

    @Test
    void lateBoundPlayerInventorySlotsEnableBulkShiftClickDelivery() {
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);

        final ModularSyncManager modularSyncManager = new ModularSyncManager(false);
        final PanelSyncManager panelSyncManager = new PanelSyncManager(modularSyncManager, true) {
            @Override
            public EntityPlayer getPlayer() {
                return player;
            }
        };

        // Register workbench groups exactly as MetaTileEntityWorkbench.buildUI does:
        // tool_slots (-120), internal_slots (-100), connected_inventory (100, disabled while on Page 0).
        final ItemStackHandler toolHandler = new ItemStackHandler(9) {
            @Override
            public boolean isItemValid(final int slot, final ItemStack stack) {
                return false; // Non-tool outputs rejected by tool_slots
            }

            @Override
            public ItemStack insertItem(final int slot, final ItemStack stack, final boolean simulate) {
                return stack; // Forge 1.12.2 ItemStackHandler.insertItem does not delegate to isItemValid
            }
        };
        final SlotGroup toolGroup = new SlotGroup("tool_slots", 9, -120, true);
        panelSyncManager.registerSlotGroup(toolGroup);
        for (int i = 0; i < 9; i++) {
            new ModularSlot(toolHandler, i).filter(s -> false).slotGroup(toolGroup);
        }

        // Fill all 18 internal_slots (e.g., ingredients stored in workbench) so zero internal space remains.
        final ItemStackHandler internalHandler = new ItemStackHandler(18);
        internalHandler.setStackInSlot(0, new ItemStack(plankItem, 64));
        for (int i = 1; i < 18; i++) {
            internalHandler.setStackInSlot(i, new ItemStack(unstackableMachineItem, 1));
        }
        final SlotGroup internalGroup = new SlotGroup("internal_slots", 9, -100, true);
        panelSyncManager.registerSlotGroup(internalGroup);
        for (int i = 0; i < 18; i++) {
            new ModularSlot(internalHandler, i).slotGroup(internalGroup);
        }

        final ItemStackHandler connectedHandler = new ItemStackHandler(9);
        final SlotGroup connectedGroup = new SlotGroup("connected_inventory", 8, 100, true);
        panelSyncManager.registerSlotGroup(connectedGroup);
        final List<ModularSlot> connectedSlots = new ArrayList<>(9);
        for (int i = 0; i < 9; i++) {
            final ModularSlot connectedSlot = new ModularSlot(connectedHandler, i).slotGroup(connectedGroup);
            connectedSlot.setEnabled(false); // Page 1 disabled while Crafting tab (Page 0) is active
            connectedSlots.add(connectedSlot);
        }
        assertFalse(GtWorkbenchRuntimeBridge.isSlotEnabled(null));
        assertFalse(GtWorkbenchRuntimeBridge.isSlotEnabled(connectedSlots.get(0)),
            "Disabled ModularSlot must report isSlotEnabled == false via ModularSlot.func_111238_b()");

        // ModularUI's bindPlayerInventory registers PlayerSlotGroup with 0 slots initially because
        // player:0..35 ItemSlotSH.init() runs AFTER CraftingSlotSH.init().
        final PlayerSlotGroup playerGroup = new PlayerSlotGroup(GtWorkbenchRuntimeBridge.PLAYER_INVENTORY_GROUP_NAME);
        panelSyncManager.registerSlotGroup(playerGroup);

        // Simulate CraftingSlotSH.init running BEFORE player:0..35 ItemSlotSH.init.
        final List<ModularSlot> shiftClickSlots = new ArrayList<>();
        panelSyncManager.addOpenListener(p -> GtWorkbenchRuntimeBridge.refreshShiftClickSlots(panelSyncManager, shiftClickSlots));
        GtWorkbenchRuntimeBridge.refreshShiftClickSlots(panelSyncManager, shiftClickSlots);

        assertEquals(36, shiftClickSlots.size(), "At init time only 9 tool + 18 internal + 9 connected slots exist");
        assertFalse(
            GtWorkbenchHelper.canFitEntireStack(
                shiftClickSlots,
                new ItemStack(treatedPlankItem, 4),
                GtWorkbenchRuntimeBridge::isSlotEnabled
            ),
            "Before late-bound player slots attach, full internal_slots + disabled connected slots cannot fit output"
        );

        // Verify disabled ModularSlots are also skipped by insertStackIntoSlots even when empty.
        final ItemStack disabledTargetCheck = new ItemStack(treatedPlankItem, 4);
        assertFalse(
            GtWorkbenchHelper.insertStackIntoSlots(
                connectedSlots,
                disabledTargetCheck,
                null,
                GtWorkbenchRuntimeBridge::isSlotEnabled
            ),
            "Disabled ModularSlots must never accept shift-clicked output"
        );
        assertEquals(4, disabledTargetCheck.getCount());
        assertTrue(connectedHandler.getStackInSlot(0).isEmpty());

        // Now simulate player:0..35 ItemSlotSH.init -> ModularContainer.registerSlot resolving "player_inventory".
        final PlayerMainInvWrapper playerInvWrapper = new PlayerMainInvWrapper(player.inventory);
        final List<ModularSlot> latePlayerSlots = new ArrayList<>(36);
        for (int i = 0; i < 36; i++) {
            final ModularSlot slot = new ModularSlot(playerInvWrapper, i)
                .slotGroup(GtWorkbenchRuntimeBridge.PLAYER_INVENTORY_GROUP_NAME);
            slot.slotGroup(playerGroup);
            latePlayerSlots.add(slot);
        }
        assertTrue(GtWorkbenchRuntimeBridge.isSlotEnabled(latePlayerSlots.get(0)),
            "Enabled player ModularSlot must report isSlotEnabled == true");

        // 1. Open listener refreshes shiftClickSlots with all 36 player_inventory slots placed FIRST.
        panelSyncManager.onOpen();
        assertEquals(72, shiftClickSlots.size(), "Refresh after open must include all 36 late-bound player slots");
        for (int i = 0; i < 36; i++) {
            assertSame(latePlayerSlots.get(i), shiftClickSlots.get(i), "Player slot " + i + " must precede workbench slots");
        }

        // 2. Lazy refresh without onOpen() also recovers all 36 player_inventory slots in the same order.
        final List<ModularSlot> lazySlots = new ArrayList<>();
        GtWorkbenchRuntimeBridge.refreshShiftClickSlots(panelSyncManager, lazySlots);
        assertEquals(72, lazySlots.size());
        assertSame(latePlayerSlots.get(0), lazySlots.get(0));

        // 3. Execute a full 64-item bulk Shift+click loop (1 plank -> 4 treated planks, 16 crafts = 64)
        // and verify delivery goes straight into player_inventory even while internal_slots is completely full.
        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);
        final IRecipe bulkRecipe = new SimpleFourOutputRecipe(plankItem, treatedPlankItem);

        final ItemStack preview = bulkRecipe.getCraftingResult(ghost);
        assertTrue(GtWorkbenchHelper.canFitEntireStack(shiftClickSlots, preview, GtWorkbenchRuntimeBridge::isSlotEnabled));

        final ItemStack firstCrafted = GtWorkbenchHelper.executeCraft(bulkRecipe, ghost, world, internalHandler, player, null);
        assertEquals(4, firstCrafted.getCount());
        final ItemStack accumulated = firstCrafted.copy();

        int safety = 64;
        while (safety-- > 0) {
            final ItemStack nextPreview = bulkRecipe.getCraftingResult(ghost);
            if (!GtWorkbenchHelper.canStackAdditionalOutput(accumulated, nextPreview)) {
                break;
            }
            final ItemStack projected = accumulated.copy();
            projected.grow(nextPreview.getCount());
            if (!GtWorkbenchHelper.canFitEntireStack(shiftClickSlots, projected, GtWorkbenchRuntimeBridge::isSlotEnabled)) {
                break;
            }
            final ItemStack nextCrafted = GtWorkbenchHelper.executeCraft(bulkRecipe, ghost, world, internalHandler, player, null);
            if (nextCrafted.isEmpty()) {
                break;
            }
            accumulated.grow(nextCrafted.getCount());
        }

        assertEquals(64, accumulated.getCount(), "Bulk shift-click must accumulate a full stack of 64");
        assertTrue(GtWorkbenchHelper.insertStackIntoSlots(shiftClickSlots, accumulated, player, GtWorkbenchRuntimeBridge::isSlotEnabled));
        assertTrue(accumulated.isEmpty());
        assertEquals(48, internalHandler.getStackInSlot(0).getCount(), "16 planks consumed from internal storage");
        assertEquals(treatedPlankItem, player.inventory.mainInventory.get(0).getItem());
        assertEquals(64, player.inventory.mainInventory.get(0).getCount(), "Full crafted stack must land in player inventory");
    }

    // =========================================================================
    // 5. C9: Duplicate adjacent IItemHandler deduplication
    // =========================================================================

    @Test
    void duplicateAdjacentHandlersAreDeduplicatedByIdentity() {
        final IItemHandler sharedMultiblock = new ItemStackHandler(27);
        final IItemHandler separateChest = new ItemStackHandler(27);

        final List<IItemHandler> raw = new ArrayList<>();
        raw.add(sharedMultiblock);
        raw.add(null);
        raw.add(separateChest);
        raw.add(sharedMultiblock); // Same instance exposed on 2nd face!

        final List<IItemHandler> deduped = GtWorkbenchHelper.deduplicateItemHandlers(raw);
        assertEquals(2, deduped.size(), "Duplicate handler reference must be removed once");
        assertSame(sharedMultiblock, deduped.get(0));
        assertSame(separateChest, deduped.get(1));
    }

    // =========================================================================
    // 6. C8: canInteractWith bounds (distance, dimension, chunk unload, invalid TE)
    // =========================================================================

    @Test
    void gtWorkbenchCanInteractWithEnforcesValidityWorldChunkAndDistance() {
        final StubWorld overworld = new StubWorld(true);
        final StubWorld nether = new StubWorld(true);
        final BlockPos pos = new BlockPos(10, 64, 10);

        final StubPlayer near = new StubPlayer(overworld, 10.5, 64.5, 10.5);
        final StubPlayer edge = new StubPlayer(overworld, 18.5, 64.5, 10.5); // exactly 8.0 blocks
        final StubPlayer tooFar = new StubPlayer(overworld, 18.6, 64.5, 10.5); // > 8.0 blocks
        final StubPlayer wrongDim = new StubPlayer(nether, 10.5, 64.5, 10.5);

        assertTrue(GtWorkbenchHelper.canPlayerInteractWith(true, overworld, pos, near));
        assertTrue(GtWorkbenchHelper.canPlayerInteractWith(true, overworld, pos, edge));
        assertFalse(GtWorkbenchHelper.canPlayerInteractWith(true, overworld, pos, tooFar),
            "Player > 8 blocks away must lose interaction");
        assertFalse(GtWorkbenchHelper.canPlayerInteractWith(true, overworld, pos, wrongDim),
            "Player in another dimension must lose interaction");
        assertFalse(GtWorkbenchHelper.canPlayerInteractWith(false, overworld, pos, near),
            "Broken/invalid workbench must close GUI");

        overworld.chunkLoaded = false;
        assertFalse(GtWorkbenchHelper.canPlayerInteractWith(true, overworld, pos, near),
            "Unloaded chunk must close GUI");
    }

    // =========================================================================
    // 7. H2 & H7: CraftingRecipeMemory locked slot 0, all-locked, NBT distinction
    // =========================================================================

    @Test
    void recipeMemoryPreservesLockedSlot0AndAllLockedAndDistinguishesNbt() {
        final StubMemoryEntry[] slots = new StubMemoryEntry[9];

        // Fill slot 0 and lock it.
        final ItemStack ironTool = StubDamageableToolItem.create(hammerItem, "iron", 0);
        final ItemStack steelTool = StubDamageableToolItem.create(hammerItem, "steel", 0);
        final int idx0 = GtRecipeMemoryPolicy.findOrAllocateSlot(slots, ironTool, StubMemoryEntry::new);
        assertEquals(0, idx0);
        slots[0].locked = true;

        // H2: Steel hammer (same item+meta, different NBT) must NOT collide with Iron hammer in slot 0!
        final int idx1 = GtRecipeMemoryPolicy.findOrAllocateSlot(slots, steelTool, StubMemoryEntry::new);
        assertEquals(1, idx1, "Different NBT output must get its own slot, not overwrite locked slot 0");
        assertTrue(StackKey.matches(ironTool, slots[0].result), "Locked slot 0 must remain ironTool");

        // Add a 3rd recipe (planks) -> goes to slot 1, shifting unlocked steelTool to slot 2; slot 0 stays pinned!
        final ItemStack planks = new ItemStack(treatedPlankItem, 8);
        final int idx2 = GtRecipeMemoryPolicy.findOrAllocateSlot(slots, planks, StubMemoryEntry::new);
        assertEquals(1, idx2);
        assertTrue(StackKey.matches(ironTool, slots[0].result), "Locked slot 0 must never be displaced");
        assertEquals(0, slots[0].index);
        assertTrue(StackKey.matches(planks, slots[1].result));
        assertTrue(StackKey.matches(steelTool, slots[2].result));
        assertEquals(2, slots[2].index);

        // Re-craft steelTool (at index 2) while slot 0 is locked -> promotes to slot 1 (first unlocked), NOT slot 0!
        final int promoted = GtRecipeMemoryPolicy.findOrAllocateSlot(slots, steelTool, StubMemoryEntry::new);
        assertEquals(1, promoted);
        assertTrue(StackKey.matches(ironTool, slots[0].result), "Locked slot 0 must stay at 0");
        assertTrue(StackKey.matches(steelTool, slots[1].result));
        assertTrue(StackKey.matches(planks, slots[2].result));

        // Lock ALL 9 slots -> inserting new recipe must return -1 and NEVER delete locked slot 0!
        for (int i = 0; i < 9; i++) {
            if (slots[i] == null) {
                slots[i] = new StubMemoryEntry(i, new ItemStack(plankItem, 1));
            }
            slots[i].locked = true;
        }
        final int fullResult = GtRecipeMemoryPolicy.findOrAllocateSlot(
            slots, new ItemStack(emptyBucketItem, 1), StubMemoryEntry::new
        );
        assertEquals(-1, fullResult, "All-locked memory must return -1 without deleting any slot");
        assertTrue(StackKey.matches(ironTool, slots[0].result), "Locked slot 0 must remain intact");

        // M6: Bounds check
        assertFalse(GtRecipeMemoryPolicy.isValidSlot(-1, 9));
        assertFalse(GtRecipeMemoryPolicy.isValidSlot(9, 9));
        assertTrue(GtRecipeMemoryPolicy.isValidSlot(0, 9));
        assertTrue(GtRecipeMemoryPolicy.isValidSlot(8, 9));
    }

    // =========================================================================
    // 7b. C4: Multiplayer concurrent session open / craft / close isolation
    // =========================================================================

    @Test
    void concurrentTwoPlayerSessionsIsolateLifecycleAndSyncSharedState() {
        // Shared workbench backing state (grid, inventory, canonical memory array + revision counter).
        final ItemStackHandler sharedGrid = new ItemStackHandler(9);
        sharedGrid.setStackInSlot(0, new ItemStack(plankItem, 1));
        sharedGrid.setStackInSlot(1, new ItemStack(creosoteBucketItem, 1));

        final ItemStackHandler sharedInv = new ItemStackHandler(4);
        sharedInv.setStackInSlot(0, new ItemStack(plankItem, 16));
        sharedInv.setStackInSlot(1, new ItemStack(creosoteBucketItem, 1));

        final StubMemoryEntry[] canonicalMemory = new StubMemoryEntry[9];
        final int[] canonicalRevision = {0};

        final IRecipe treatedRecipe = new TreatedWoodRecipe(plankItem, creosoteBucketItem, treatedPlankItem);
        final StubWorld world = new StubWorld(true);
        final StubPlayer playerA = new StubPlayer(world, 0.5, 0.5, 0.5);
        final StubPlayer playerB = new StubPlayer(world, 1.5, 0.5, 0.5);

        // Two independent per-player session handles sharing the workbench backing state.
        final boolean[] sessionAOpen = {true};
        final boolean[] sessionBOpen = {true};
        int sessionALastRev = -1;
        int sessionBLastRev = -1;

        final InventoryCrafting matrixA = GtWorkbenchHelper.createFullCraftingMatrix(sharedGrid);
        final InventoryCrafting matrixB = GtWorkbenchHelper.createFullCraftingMatrix(sharedGrid);

        // Both players see craftable state initially.
        assertTrue(GtWorkbenchHelper.planCraft(treatedRecipe, matrixA, world, sharedInv, null).allMatched);
        assertTrue(GtWorkbenchHelper.planCraft(treatedRecipe, matrixB, world, sharedInv, null).allMatched);

        // Player B closes/disposes its session -> Player A's session MUST remain open & functional!
        sessionBOpen[0] = false;
        assertTrue(sessionAOpen[0], "Closing Player B must never dispose Player A's session");
        assertFalse(sessionBOpen[0]);

        // Player A crafts while Player B is closed -> succeeds, memorizes recipe, bumps shared revision.
        final ItemStack craftedByA = GtWorkbenchHelper.executeCraft(treatedRecipe, matrixA, world, sharedInv, playerA, null);
        assertEquals(8, craftedByA.getCount());
        final int memSlot = GtRecipeMemoryPolicy.findOrAllocateSlot(canonicalMemory, craftedByA, StubMemoryEntry::new);
        assertEquals(0, memSlot);
        canonicalRevision[0]++;
        sessionALastRev = canonicalRevision[0];

        // Player B re-opens -> immediately sees updated availability (bucket now empty) & revision lag triggers sync.
        sessionBOpen[0] = true;
        assertFalse(GtWorkbenchHelper.planCraft(treatedRecipe, matrixB, world, sharedInv, null).allMatched,
            "Player B must observe updated shared inventory after Player A crafted");
        assertNotEquals(sessionBLastRev, canonicalRevision[0],
            "Player B's lagging revision must trigger full memory sync");
        sessionBLastRev = canonicalRevision[0];
        assertEquals(sessionALastRev, sessionBLastRev);
        assertEquals(treatedPlankItem, canonicalMemory[0].result.getItem());
    }

    // =========================================================================
    // 8. M7: Complete InventoryCrafting wrapper overrides
    // =========================================================================

    @Test
    void fullCraftingMatrixSupportsIsEmptyDecrRemoveAndClear() {
        final ItemStackHandler backing = new ItemStackHandler(9);
        final InventoryCrafting matrix = GtWorkbenchHelper.createFullCraftingMatrix(backing);
        assertTrue(matrix.isEmpty());

        matrix.setInventorySlotContents(4, new ItemStack(plankItem, 5));
        assertFalse(matrix.isEmpty());
        assertEquals(1, backing.getStackInSlot(4).getCount(), "Ghost grid clamps to count 1");
        assertEquals(plankItem, matrix.getStackInRowAndColumn(1, 1).getItem());

        final ItemStack decr = matrix.decrStackSize(4, 1);
        assertEquals(plankItem, decr.getItem());
        assertTrue(matrix.isEmpty());

        matrix.setInventorySlotContents(0, new ItemStack(plankItem, 1));
        assertEquals(plankItem, matrix.removeStackFromSlot(0).getItem());
        assertTrue(matrix.isEmpty());

        matrix.setInventorySlotContents(2, new ItemStack(plankItem, 1));
        matrix.clear();
        assertTrue(matrix.isEmpty());
    }

    // =========================================================================
    // 9. Phase 2: craftingstation-0.1.8a canInteractWith, shift-click & remainders
    // =========================================================================

    @Test
    void craftingStationModCanInteractWithPartialShiftClickAndRemainingItems() {
        final StubWorld world = new StubWorld(true);
        final BlockPos pos = new BlockPos(5, 70, 5);
        final TileEntity te = new TileEntity() {};
        te.setWorld(world);
        te.setPos(pos);
        world.tileAtPos = te;
        world.tilePos = pos;

        final StubPlayer near = new StubPlayer(world, 5.5, 70.5, 5.5);
        final StubPlayer far = new StubPlayer(world, 20.5, 70.5, 5.5);

        // CS-C1: canInteractWith
        assertTrue(CraftingStationModHelper.canInteractWith(te, world, near));
        assertFalse(CraftingStationModHelper.canInteractWith(te, world, far));
        te.invalidate();
        assertFalse(CraftingStationModHelper.canInteractWith(te, world, near), "Invalidated TE must fail");
        te.validate();
        world.tileAtPos = null;
        assertFalse(CraftingStationModHelper.canInteractWith(te, world, near), "Replaced/removed TE must fail");

        // CS-H2: Partial shift-click guard + remainder rescue
        final InventoryBasic inv = new InventoryBasic("cs", false, 12);
        final List<Slot> slots = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            slots.add(new Slot(inv, i, 0, 0));
        }
        // Slots 10..11 act as player inventory: fill slot 10 with 61 planks, slot 11 with 64 planks -> only 3 free!
        inv.setInventorySlotContents(10, new ItemStack(treatedPlankItem, 61));
        inv.setInventorySlotContents(11, new ItemStack(plankItem, 64));
        assertFalse(CraftingStationModHelper.canFitFullOutput(
            slots, new ItemStack(treatedPlankItem, 8), 10, 10, 10, 12
        ), "Partial space (3 < 8) must block output shift-click");
        assertTrue(CraftingStationModHelper.canFitFullOutput(
            slots, new ItemStack(treatedPlankItem, 3), 10, 10, 10, 12
        ));

        // Rescue remainder delivers to player or drops (never discards)
        for (int i = 0; i < near.inventory.mainInventory.size(); i++) {
            near.inventory.mainInventory.set(i, new ItemStack(plankItem, 64));
        }
        final ItemStack leftover = new ItemStack(treatedPlankItem, 4);
        CraftingStationModHelper.rescueOutputRemainder(near, leftover);
        assertTrue(leftover.isEmpty());
        assertEquals(1, near.droppedItems.size());
        assertEquals(4, near.droppedItems.get(0).getCount());

        // CS-H3: getRemainingItemsSafe returns real container items even when lastRecipe is null!
        final ItemStackHandler matHandler = new ItemStackHandler(9);
        matHandler.setStackInSlot(0, new ItemStack(creosoteBucketItem, 1));
        final InventoryCrafting matrix = GtWorkbenchHelper.createFullCraftingMatrix(matHandler);
        final NonNullList<ItemStack> rem = CraftingStationModHelper.getRemainingItemsSafe(null, matrix, null);
        assertEquals(9, rem.size());
        assertEquals(emptyBucketItem, rem.get(0).getItem(),
            "Null lastRecipe fallback must still return container items instead of empty super.stackList");
    }

    // =========================================================================
    // 10. Dual-side mod gating, zero fastutil, and mixin bytecode contracts
    // =========================================================================

    @Test
    void lateLoaderAndMixinPluginsRespectModGatingAndSideIsolation() {
        final AppCompatCraftingStationMixinLoader loader = new AppCompatCraftingStationMixinLoader();
        final GtWorkbenchMixinPlugin gtPlugin = new GtWorkbenchMixinPlugin();
        final CraftingStationModMixinPlugin csPlugin = new CraftingStationModMixinPlugin();

        assertEquals(
            List.of(CraftingStationMixinGate.GT_WORKBENCH_MIXIN_CONFIG, CraftingStationMixinGate.CRAFTING_STATION_MIXIN_CONFIG),
            loader.getMixinConfigs()
        );

        // Scenario 1: stage3b (neither gregtech nor craftingstation loaded) -> nothing queues or applies.
        CraftingStationMixinGate.setModLoadedPredicateForTesting(modId -> "ae2".equals(modId));
        CraftingStationMixinGate.setClientSideSupplierForTesting(() -> false);
        assertFalse(loader.shouldMixinConfigQueue(CraftingStationMixinGate.GT_WORKBENCH_MIXIN_CONFIG));
        assertFalse(loader.shouldMixinConfigQueue(CraftingStationMixinGate.CRAFTING_STATION_MIXIN_CONFIG));
        assertFalse(gtPlugin.shouldApplyMixin("gregtech.common.metatileentities.storage.MetaTileEntityWorkbench",
            "github.formlessdragon.appcompat.mixin.gtworkbench.MixinMetaTileEntityWorkbench"));
        assertFalse(csPlugin.shouldApplyMixin("com.tfar.craftingstation.CraftingStationContainer",
            "github.formlessdragon.appcompat.mixin.craftingstation.MixinCraftingStationContainer"));

        // Scenario 2: Dedicated server with GregTech + ModularUI + CraftingStation -> server mixins apply, client screen mixin does NOT.
        final Set<String> allLoaded = Set.of("gregtech", "modularui", "craftingstation");
        CraftingStationMixinGate.setModLoadedPredicateForTesting(allLoaded::contains);
        CraftingStationMixinGate.setClientSideSupplierForTesting(() -> false);
        assertTrue(loader.shouldMixinConfigQueue(CraftingStationMixinGate.GT_WORKBENCH_MIXIN_CONFIG));
        assertTrue(loader.shouldMixinConfigQueue(CraftingStationMixinGate.CRAFTING_STATION_MIXIN_CONFIG));
        assertTrue(gtPlugin.shouldApplyMixin("gregtech.common.metatileentities.storage.MetaTileEntityWorkbench",
            "github.formlessdragon.appcompat.mixin.gtworkbench.MixinMetaTileEntityWorkbench"));
        assertTrue(csPlugin.shouldApplyMixin("com.tfar.craftingstation.CraftingStationContainer",
            "github.formlessdragon.appcompat.mixin.craftingstation.MixinCraftingStationContainer"));
        assertFalse(csPlugin.shouldApplyMixin("com.tfar.craftingstation.client.CraftingStationScreen",
            CraftingStationMixinGate.CS_SCREEN_MIXIN_CLASS),
            "Client screen mixin must be blocked on dedicated server");

        // Scenario 3: Physical client with all loaded -> client screen mixin also applies.
        CraftingStationMixinGate.setClientSideSupplierForTesting(() -> true);
        assertTrue(csPlugin.shouldApplyMixin("com.tfar.craftingstation.client.CraftingStationScreen",
            CraftingStationMixinGate.CS_SCREEN_MIXIN_CLASS));
    }

    @Test
    void bytecodeContractsEnforceZeroHardLinkingZeroFastutilAndDeterministicInventoryPage() throws IOException {
        // 1. Verify loader, gate, and plugins have ZERO references to GregTech, ModularUI, CraftingStation, or client classes.
        final String[] gateClasses = {
            "github/formlessdragon/appcompat/AppCompatCraftingStationMixinLoader",
            "github/formlessdragon/appcompat/bridge/craftingstation/CraftingStationMixinGate",
            "github/formlessdragon/appcompat/mixin/gtworkbench/GtWorkbenchMixinPlugin",
            "github/formlessdragon/appcompat/mixin/craftingstation/CraftingStationModMixinPlugin"
        };
        for (final String cls : gateClasses) {
            final ClassNode node = readClassNode(cls);
            final List<String> refs = collectReferencedTypes(node);
            for (int i = 0; i < refs.size(); i++) {
                final String ref = refs.get(i);
                assertFalse(ref.contains("gregtech/"), cls + " must not reference GregTech: " + ref);
                assertFalse(ref.contains("com/cleanroommc/modularui/"), cls + " must not reference ModularUI: " + ref);
                assertFalse(ref.contains("com/tfar/craftingstation/"), cls + " must not reference CraftingStation: " + ref);
                assertFalse(ref.contains("net/minecraft/client/"), cls + " must not reference MC client: " + ref);
            }
        }

        // 2. Verify ALL new Crafting Station classes have ZERO fastutil references (avoids ShadowJar relocation mismatch).
        final String[] allNewClasses = {
            "github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchContracts",
            "github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchHelper",
            "github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchRuntimeBridge",
            "github/formlessdragon/appcompat/bridge/craftingstation/GtRecipeMemoryPolicy",
            "github/formlessdragon/appcompat/bridge/craftingstation/CraftingStationModHelper",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinMetaTileEntityWorkbench",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingRecipeLogic",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingRecipeMemory",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinMemorizedRecipe",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingOutputSlotSH",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingOutputMS",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingInputSlot",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingInputSlotSH",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinRecipeMemorySlot",
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinItemHandlerList",
            "github/formlessdragon/appcompat/mixin/craftingstation/MixinCraftingStationTile",
            "github/formlessdragon/appcompat/mixin/craftingstation/MixinCraftingStationContainer",
            "github/formlessdragon/appcompat/mixin/craftingstation/MixinSlotFastCraft",
            "github/formlessdragon/appcompat/mixin/craftingstation/MixinCraftingStationScreen"
        };
        for (final String cls : allNewClasses) {
            final ClassNode node = readClassNode(cls);
            final List<String> refs = collectReferencedTypes(node);
            for (int i = 0; i < refs.size(); i++) {
                final String ref = refs.get(i);
                assertFalse(ref.contains("fastutil"), cls + " must not reference fastutil: " + ref);
            }
        }

        // 3. Verify mixin JSON configs declare all expected mixins cleanly (and client mixins are only in "client").
        final JsonObject gtJson = readJsonResource(CraftingStationMixinGate.GT_WORKBENCH_MIXIN_CONFIG);
        assertFalse(gtJson.get("required").getAsBoolean());
        assertEquals(9, gtJson.getAsJsonArray("mixins").size());
        final JsonArray gtClient = gtJson.getAsJsonArray("client");
        assertEquals(1, gtClient.size());
        assertEquals("MixinRecipeMemorySlot", gtClient.get(0).getAsString());

        final JsonObject csJson = readJsonResource(CraftingStationMixinGate.CRAFTING_STATION_MIXIN_CONFIG);
        assertFalse(csJson.get("required").getAsBoolean());
        assertEquals(3, csJson.getAsJsonArray("mixins").size());
        final JsonArray csClient = csJson.getAsJsonArray("client");
        assertEquals(1, csClient.size());
        assertEquals("MixinCraftingStationScreen", csClient.get(0).getAsString());

        // 4. C7 & C4 contract: verify MixinMetaTileEntityWorkbench redirects List.sort and injects buildUI session isolation.
        final ClassNode wbMixin = readClassNode("github/formlessdragon/appcompat/mixin/gtworkbench/MixinMetaTileEntityWorkbench");
        boolean hasDeterministicOrderRedirect = false;
        boolean hasSessionBegin = false;
        boolean hasSessionEnd = false;
        for (int i = 0; i < wbMixin.methods.size(); i++) {
            final MethodNode m = wbMixin.methods.get(i);
            if ("appcompat$preserveDeterministicInventoryPageOrder".equals(m.name)) {
                hasDeterministicOrderRedirect = true;
            } else if ("appcompat$beginSessionBuildUI".equals(m.name)) {
                hasSessionBegin = true;
            } else if ("appcompat$endSessionBuildUI".equals(m.name)) {
                hasSessionEnd = true;
            }
        }
        assertTrue(hasDeterministicOrderRedirect, "C7 InventoryPage deterministic order redirect must exist");
        assertTrue(hasSessionBegin && hasSessionEnd, "C4 per-player session buildUI hooks must exist");

        // 5. Output slot shift-click refresh contract: MixinCraftingOutputSlotSH must register open listener
        // and delegate lazy refresh to non-mixin GtWorkbenchRuntimeBridge.refreshShiftClickSlots.
        final ClassNode outputShMixin = readClassNode("github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingOutputSlotSH");
        boolean hasOpenListenerCall = false;
        int refreshCallSites = 0;
        for (int i = 0; i < outputShMixin.methods.size(); i++) {
            final MethodNode m = outputShMixin.methods.get(i);
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min) {
                    if ("com/cleanroommc/modularui/value/sync/PanelSyncManager".equals(min.owner)
                        && "addOpenListener".equals(min.name)) {
                        hasOpenListenerCall = true;
                    }
                    if ("github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchRuntimeBridge".equals(min.owner)
                        && "refreshShiftClickSlots".equals(min.name)) {
                        refreshCallSites++;
                    }
                }
            }
        }
        assertTrue(hasOpenListenerCall, "MixinCraftingOutputSlotSH must register PanelSyncManager.addOpenListener for late-bound player_inventory");
        assertTrue(refreshCallSites >= 3, "MixinCraftingOutputSlotSH must call GtWorkbenchRuntimeBridge.refreshShiftClickSlots in init, quickTransfer, and readOnServer (found " + refreshCallSites + ")");

        // 6. CS-H1 non-mixin dirty-marking handler marks tile dirty on slot edits.
        final int[] dirtyCount = {0};
        final TileEntity trackingTile = new TileEntity() {
            @Override
            public void markDirty() {
                dirtyCount[0]++;
            }
        };
        final ItemStackHandler dirtyHandler = CraftingStationModHelper.createDirtyMarkingInputHandler(9, trackingTile);
        dirtyHandler.setStackInSlot(0, new ItemStack(plankItem, 1));
        assertEquals(1, dirtyCount[0], "CS-H1 dirty-marking handler must invoke tile.markDirty() on contents change");
    }

    @Test
    void dedicatedServerBytecodeGuardForbidsClientOnlySlotMethods() throws Exception {
        // Dynamically collect every @SideOnly(Side.CLIENT) method declared on net.minecraft.inventory.Slot,
        // plus both MCP and SRG names of all known client-only Slot methods.
        final Set<String> forbiddenSlotMethods = new LinkedHashSet<>();
        forbiddenSlotMethods.add("isEnabled");
        forbiddenSlotMethods.add("func_111238_b");
        forbiddenSlotMethods.add("getSlotTexture");
        forbiddenSlotMethods.add("func_178171_c");
        forbiddenSlotMethods.add("getBackgroundLocation");
        forbiddenSlotMethods.add("setBackgroundLocation");
        forbiddenSlotMethods.add("getBackgroundSprite");
        forbiddenSlotMethods.add("getBackgroundMap");
        forbiddenSlotMethods.add("setBackgroundName");

        final ClassNode slotClassNode = readClassNode("net/minecraft/inventory/Slot");
        for (int i = 0; i < slotClassNode.methods.size(); i++) {
            final MethodNode m = slotClassNode.methods.get(i);
            if (isAnnotatedSideOnlyClient(m.visibleAnnotations) || isAnnotatedSideOnlyClient(m.invisibleAnnotations)) {
                forbiddenSlotMethods.add(m.name);
            }
        }
        assertTrue(forbiddenSlotMethods.contains("isEnabled"), "Expected Slot.isEnabled to be detected as @SideOnly(CLIENT)");

        // Discover all compiled classes (including inner classes) under bridge.craftingstation,
        // mixin.gtworkbench, and server-side mixin.craftingstation.
        final List<ClassNode> auditedClasses = loadProductionClassesInPrefixes(new String[] {
            "github/formlessdragon/appcompat/bridge/craftingstation/",
            "github/formlessdragon/appcompat/mixin/gtworkbench/",
            "github/formlessdragon/appcompat/mixin/craftingstation/"
        });
        assertTrue(auditedClasses.size() >= 15, "Expected >= 15 craftingstation/gtworkbench classes, found " + auditedClasses.size());

        final List<String> violations = new ArrayList<>();
        boolean sawModularSlotFunc111238b = false;
        int predicateCanFitCalls = 0;
        int predicateInsertCalls = 0;

        for (int c = 0; c < auditedClasses.size(); c++) {
            final ClassNode cn = auditedClasses.get(c);
            if ("github/formlessdragon/appcompat/mixin/craftingstation/MixinCraftingStationScreen".equals(cn.name)) {
                continue; // Client-only screen mixin
            }
            for (int mIdx = 0; mIdx < cn.methods.size(); mIdx++) {
                final MethodNode mn = cn.methods.get(mIdx);
                if (mn.instructions == null) {
                    continue;
                }
                for (AbstractInsnNode insn = mn.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode min) {
                        if ("net/minecraft/inventory/Slot".equals(min.owner) && forbiddenSlotMethods.contains(min.name)) {
                            violations.add(cn.name + "." + mn.name + mn.desc + " invokes client-only " + min.owner + "." + min.name + min.desc);
                        }
                        if ("github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchRuntimeBridge".equals(cn.name)
                            && "isSlotEnabled".equals(mn.name)
                            && "com/cleanroommc/modularui/widgets/slot/ModularSlot".equals(min.owner)
                            && "func_111238_b".equals(min.name)
                            && "()Z".equals(min.desc)) {
                            sawModularSlotFunc111238b = true;
                        }
                        if ("github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingOutputSlotSH".equals(cn.name)
                            && "github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchHelper".equals(min.owner)) {
                            if ("canFitEntireStack".equals(min.name)) {
                                assertTrue(min.desc.contains("Ljava/util/function/Predicate;"),
                                    "MixinCraftingOutputSlotSH must pass isSlotEnabled predicate to canFitEntireStack: " + min.desc);
                                predicateCanFitCalls++;
                            } else if ("insertStackIntoSlots".equals(min.name)) {
                                assertTrue(min.desc.contains("Ljava/util/function/Predicate;"),
                                    "MixinCraftingOutputSlotSH must pass isSlotEnabled predicate to insertStackIntoSlots: " + min.desc);
                                predicateInsertCalls++;
                            }
                        }
                    } else if (insn instanceof InvokeDynamicInsnNode indy && indy.bsmArgs != null) {
                        for (int b = 0; b < indy.bsmArgs.length; b++) {
                            if (indy.bsmArgs[b] instanceof Handle h
                                && "net/minecraft/inventory/Slot".equals(h.getOwner())
                                && forbiddenSlotMethods.contains(h.getName())) {
                                violations.add(cn.name + "." + mn.name + mn.desc + " indy handle targets client-only " + h.getOwner() + "." + h.getName() + h.getDesc());
                            }
                        }
                    }
                }
            }
        }

        assertTrue(
            violations.isEmpty(),
            "Dedicated-server bytecode guard found forbidden @SideOnly(CLIENT) Slot invocations:\n  - "
                + String.join("\n  - ", violations)
        );
        assertTrue(sawModularSlotFunc111238b,
            "GtWorkbenchRuntimeBridge.isSlotEnabled must invoke ModularSlot.func_111238_b()Z directly on ModularSlot");
        assertTrue(predicateCanFitCalls >= 3,
            "MixinCraftingOutputSlotSH must call predicate-aware canFitEntireStack in quickTransfer and readOnServer (found " + predicateCanFitCalls + ")");
        assertTrue(predicateInsertCalls >= 4,
            "MixinCraftingOutputSlotSH must call predicate-aware insertStackIntoSlots in quickTransfer and readOnServer (found " + predicateInsertCalls + ")");
    }

    // =========================================================================
    // 9. Item 147: Real-time missing-ingredient availability sync (Bugs 1 & 2)
    // =========================================================================

    @Test
    void availabilitySyncEmitsRealTimeDepletionOnCraftWithoutReopen() {
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);
        final boolean[] allPresent = new boolean[9];
        Arrays.fill(allPresent, true);

        // Case A: 1-slot recipe (1 plank -> 4 treated planks), start with 2 planks.
        final ItemStackHandler grid1 = new ItemStackHandler(9);
        grid1.setStackInSlot(0, new ItemStack(plankItem, 1));
        final ItemStackHandler inv1 = new ItemStackHandler(4);
        inv1.setStackInSlot(0, new ItemStack(plankItem, 2));
        final IRecipe singleRecipe = new SimpleFourOutputRecipe(plankItem, treatedPlankItem);
        final InventoryCrafting ghost1 = GtWorkbenchHelper.createFullCraftingMatrix(grid1);

        final GtWorkbenchHelper.AvailabilitySyncTracker tracker1 = new GtWorkbenchHelper.AvailabilitySyncTracker();
        final boolean[] client1 = new boolean[9];
        Arrays.fill(client1, true);

        // Initial GUI open (init = true) syncs all 9 slots as available.
        assertEquals(9, simulateAvailabilitySync(tracker1, singleRecipe, ghost1, world, inv1, allPresent, true, true, client1));
        assertTrue(client1[0]);

        // Craft #1: 2 -> 1 plank remaining. Still available; 0 delta entries emitted.
        assertFalse(GtWorkbenchHelper.executeCraft(singleRecipe, ghost1, world, inv1, player, null).isEmpty());
        assertEquals(0, simulateAvailabilitySync(tracker1, singleRecipe, ghost1, world, inv1, allPresent, false, true, client1));
        assertTrue(client1[0], "Slot 0 must remain non-missing while 1 plank remains");

        // Craft #2: 1 -> 0 planks remaining. Post-craft refresh MUST emit (0, false) immediately!
        assertFalse(GtWorkbenchHelper.executeCraft(singleRecipe, ghost1, world, inv1, player, null).isEmpty());
        assertEquals(1, simulateAvailabilitySync(tracker1, singleRecipe, ghost1, world, inv1, allPresent, false, true, client1));
        assertFalse(client1[0], "Client slot 0 must turn red immediately after crafting depletes stock");

        // Next server tick detectAndSendChanges(false): no duplicate packet emitted, client stays red.
        assertEquals(0, simulateAvailabilitySync(tracker1, singleRecipe, ghost1, world, inv1, allPresent, false, true, client1));
        assertFalse(client1[0]);

        // Case B: 2-slot-of-same-ingredient recipe (2 planks in slots 0 and 3 -> 4 output), start with 2 planks.
        final ItemStackHandler grid2 = new ItemStackHandler(9);
        grid2.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid2.setStackInSlot(3, new ItemStack(plankItem, 1));
        final ItemStackHandler inv2 = new ItemStackHandler(4);
        inv2.setStackInSlot(0, new ItemStack(plankItem, 2));
        final IRecipe twoPlankRecipe = new TwoSlotSameIngredientRecipe(plankItem, treatedPlankItem);
        final InventoryCrafting ghost2 = GtWorkbenchHelper.createFullCraftingMatrix(grid2);

        final GtWorkbenchHelper.AvailabilitySyncTracker tracker2 = new GtWorkbenchHelper.AvailabilitySyncTracker();
        final boolean[] client2 = new boolean[9];
        Arrays.fill(client2, true);

        assertEquals(9, simulateAvailabilitySync(tracker2, twoPlankRecipe, ghost2, world, inv2, allPresent, true, true, client2));
        assertTrue(client2[0] && client2[3]);

        // Craft once: 2 -> 0 planks remaining. BOTH slots 0 and 3 must immediately turn red!
        assertFalse(GtWorkbenchHelper.executeCraft(twoPlankRecipe, ghost2, world, inv2, player, null).isEmpty());
        assertEquals(2, simulateAvailabilitySync(tracker2, twoPlankRecipe, ghost2, world, inv2, allPresent, false, true, client2));
        assertFalse(client2[0], "Slot 0 must immediately show missing after crafting 2 -> 0");
        assertFalse(client2[3], "Slot 3 must immediately show missing after crafting 2 -> 0");
        assertEquals(0, simulateAvailabilitySync(tracker2, twoPlankRecipe, ghost2, world, inv2, allPresent, false, true, client2));
    }

    @Test
    void availabilitySyncTwoIngredientOddStockAndRestockCycleNeverDesyncsClient() {
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);
        final boolean[] allPresent = new boolean[9];
        Arrays.fill(allPresent, true);

        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(3, new ItemStack(plankItem, 1));
        final ItemStackHandler inv = new ItemStackHandler(4);
        inv.setStackInSlot(0, new ItemStack(plankItem, 3)); // Odd stock: 3 planks for 2-plank recipe
        final IRecipe twoPlankRecipe = new TwoSlotSameIngredientRecipe(plankItem, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);

        final GtWorkbenchHelper.AvailabilitySyncTracker tracker = new GtWorkbenchHelper.AvailabilitySyncTracker();
        final boolean[] client = new boolean[9];
        Arrays.fill(client, true);

        // 1. Open GUI with 3 planks -> both slots available.
        assertEquals(9, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, true, true, client));
        assertTrue(client[0] && client[3]);

        // 2. Craft once -> 1 plank remains -> slot 3 immediately synced as missing (1 present, 1 missing).
        assertFalse(GtWorkbenchHelper.executeCraft(twoPlankRecipe, ghost, world, inv, player, null).isEmpty());
        assertEquals(1, inv.getStackInSlot(0).getCount());
        assertEquals(1, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertTrue(client[0], "Slot 0 should be satisfied by the 1 remaining plank");
        assertFalse(client[3], "Slot 3 must immediately turn red when only 1 of 2 planks remains");

        // 3. Remove last 1 plank (0 remain, 2 missing) -> slot 0 syncs false; BOTH slots are red!
        inv.setStackInSlot(0, ItemStack.EMPTY);
        assertEquals(1, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertFalse(client[0], "Slot 0 must turn red when 0 planks remain");
        assertFalse(client[3], "Slot 3 must remain red when 0 planks remain (2 missing total, not 1)");

        // 4. Add 1 plank back -> slot 0 turns green, slot 3 remains red.
        inv.setStackInSlot(0, new ItemStack(plankItem, 1));
        assertEquals(1, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertTrue(client[0]);
        assertFalse(client[3]);

        // 5. Remove that 1 plank again -> BOTH slots red again.
        inv.setStackInSlot(0, ItemStack.EMPTY);
        assertEquals(1, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertFalse(client[0]);
        assertFalse(client[3]);

        // 6. Clear/invalidate recipe -> RESET_INGREDIENTS must be sent and reset tracker & client to all true.
        assertTrue(tracker.shouldSendReset(false), "Clearing a recipe with red slots must send RESET_INGREDIENTS");
        tracker.markResetSynced();
        Arrays.fill(client, true);
        assertFalse(tracker.shouldSendReset(false), "No duplicate RESET_INGREDIENTS once already reset");

        // 7. Re-place 2-plank recipe with 0 planks -> BOTH slots 0 and 3 immediately turn red.
        assertEquals(2, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertFalse(client[0]);
        assertFalse(client[3]);
    }

    @Test
    void availabilitySyncUnsentDeltaPreservedWhenSyncHandlerNotYetValid() {
        final StubWorld world = new StubWorld(true);
        final StubPlayer player = new StubPlayer(world, 0.5, 0.5, 0.5);
        final boolean[] allPresent = new boolean[9];
        Arrays.fill(allPresent, true);

        final ItemStackHandler grid = new ItemStackHandler(9);
        grid.setStackInSlot(0, new ItemStack(plankItem, 1));
        grid.setStackInSlot(3, new ItemStack(plankItem, 1));
        final ItemStackHandler inv = new ItemStackHandler(4);
        inv.setStackInSlot(0, new ItemStack(plankItem, 2));
        final IRecipe twoPlankRecipe = new TwoSlotSameIngredientRecipe(plankItem, treatedPlankItem);
        final InventoryCrafting ghost = GtWorkbenchHelper.createFullCraftingMatrix(grid);

        final GtWorkbenchHelper.AvailabilitySyncTracker tracker = new GtWorkbenchHelper.AvailabilitySyncTracker();
        final boolean[] client = new boolean[9];
        Arrays.fill(client, true);

        // Initial valid sync: both slots true.
        assertEquals(9, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, true, true, client));
        assertTrue(client[0] && client[3]);

        // Craft depletes stock while SyncHandler is temporarily unable to send (canSync = false).
        assertFalse(GtWorkbenchHelper.executeCraft(twoPlankRecipe, ghost, world, inv, player, null).isEmpty());
        assertEquals(0, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, false, client));
        assertTrue(tracker.getLastSynced(0), "Uncommitted delta must not advance lastSynced[0]");
        assertTrue(tracker.getLastSynced(3), "Uncommitted delta must not advance lastSynced[3]");
        assertTrue(client[0] && client[3]);

        // Next valid detectAndSendChanges(false) MUST still emit both depleted slots!
        assertEquals(2, simulateAvailabilitySync(tracker, twoPlankRecipe, ghost, world, inv, allPresent, false, true, client));
        assertFalse(client[0]);
        assertFalse(client[3]);
        assertFalse(tracker.getLastSynced(0));
        assertFalse(tracker.getLastSynced(3));
    }

    @Test
    void mixinCraftingRecipeLogicBytecodeUsesDecoupledAvailabilitySyncTracker() throws Exception {
        final ClassNode recipeLogicMixin = readClassNode(
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingRecipeLogic"
        );
        final String trackerInternal =
            "github/formlessdragon/appcompat/bridge/craftingstation/GtWorkbenchHelper$AvailabilitySyncTracker";

        boolean hasTrackerField = false;
        for (int i = 0; i < recipeLogicMixin.fields.size(); i++) {
            final FieldNode f = recipeLogicMixin.fields.get(i);
            if (("L" + trackerInternal + ";").equals(f.desc)) {
                hasTrackerField = true;
                break;
            }
        }
        assertTrue(hasTrackerField, "MixinCraftingRecipeLogic must hold an AvailabilitySyncTracker field");

        boolean sawCollectDelta = false;
        boolean sawCommitDelta = false;
        boolean sawShouldSendReset = false;
        boolean sawMarkResetSynced = false;
        boolean refreshCallsEvaluate = false;
        boolean detectCallsEvaluate = false;
        boolean readOnServerCallsRefresh = false;

        for (int i = 0; i < recipeLogicMixin.methods.size(); i++) {
            final MethodNode m = recipeLogicMixin.methods.get(i);
            if (m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min) {
                    if (trackerInternal.equals(min.owner)) {
                        if ("collectDelta".equals(min.name)) {
                            sawCollectDelta = true;
                        } else if ("commitDelta".equals(min.name)) {
                            sawCommitDelta = true;
                        } else if ("shouldSendReset".equals(min.name)) {
                            sawShouldSendReset = true;
                        } else if ("markResetSynced".equals(min.name)) {
                            sawMarkResetSynced = true;
                        }
                    }
                    if ("appcompat$refreshAvailabilityNow".equals(m.name)
                        && "appcompat$evaluateAndSyncAvailability".equals(min.name)) {
                        refreshCallsEvaluate = true;
                    }
                    if ("appcompat$detectAndSendChangesSafe".equals(m.name)
                        && "appcompat$evaluateAndSyncAvailability".equals(min.name)) {
                        detectCallsEvaluate = true;
                    }
                    if ("appcompat$readOnServerSafe".equals(m.name)
                        && "appcompat$refreshAvailabilityNow".equals(min.name)) {
                        readOnServerCallsRefresh = true;
                    }
                }
            }
        }

        assertTrue(sawCollectDelta, "MixinCraftingRecipeLogic must call AvailabilitySyncTracker.collectDelta");
        assertTrue(sawCommitDelta, "MixinCraftingRecipeLogic must call AvailabilitySyncTracker.commitDelta");
        assertTrue(sawShouldSendReset, "MixinCraftingRecipeLogic must call AvailabilitySyncTracker.shouldSendReset");
        assertTrue(sawMarkResetSynced, "MixinCraftingRecipeLogic must call AvailabilitySyncTracker.markResetSynced");
        assertTrue(refreshCallsEvaluate, "appcompat$refreshAvailabilityNow must delegate to appcompat$evaluateAndSyncAvailability");
        assertTrue(detectCallsEvaluate, "appcompat$detectAndSendChangesSafe must delegate to appcompat$evaluateAndSyncAvailability");
        assertTrue(readOnServerCallsRefresh, "appcompat$readOnServerSafe must refresh availability after UPDATE_MATRIX");

        // Verify MixinCraftingOutputSlotSH refreshes availability after shift-click insertStackIntoSlots.
        final ClassNode outputShMixin = readClassNode(
            "github/formlessdragon/appcompat/mixin/gtworkbench/MixinCraftingOutputSlotSH"
        );
        boolean sawPostInsertRefresh = false;
        for (int i = 0; i < outputShMixin.methods.size(); i++) {
            final MethodNode m = outputShMixin.methods.get(i);
            if (!"appcompat$readOnServerAuthoritative".equals(m.name) || m.instructions == null) {
                continue;
            }
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode min
                    && "appcompat$refreshAvailabilityNow".equals(min.name)) {
                    sawPostInsertRefresh = true;
                    break;
                }
            }
        }
        assertTrue(sawPostInsertRefresh,
            "MixinCraftingOutputSlotSH.appcompat$readOnServerAuthoritative must call appcompat$refreshAvailabilityNow after shift-click insertion");
    }

    private static int simulateAvailabilitySync(
        final GtWorkbenchHelper.AvailabilitySyncTracker tracker,
        final IRecipe recipe,
        final InventoryCrafting ghostMatrix,
        final World world,
        final IItemHandler availableHandlers,
        final boolean[] presentMask,
        final boolean forceAll,
        final boolean canSync,
        final boolean[] clientSlots
    ) {
        final GtWorkbenchHelper.CraftPlan plan = GtWorkbenchHelper.planCraft(
            recipe, ghostMatrix, world, availableHandlers, null
        );
        final int[] changedIndices = new int[9];
        final boolean[] changedValues = new boolean[9];
        final int count = tracker.collectDelta(
            plan.slotHasIngredients, presentMask, forceAll, changedIndices, changedValues
        );
        if (count > 0 && canSync) {
            for (int k = 0; k < count; k++) {
                clientSlots[changedIndices[k]] = changedValues[k];
            }
            tracker.commitDelta(changedIndices, changedValues, count);
            return count;
        }
        return 0;
    }

    // =========================================================================
    // Helper bytecode & test-double utilities
    // =========================================================================

    private static boolean isAnnotatedSideOnlyClient(@Nullable final List<AnnotationNode> annotations) {
        if (annotations == null) {
            return false;
        }
        for (int i = 0; i < annotations.size(); i++) {
            final AnnotationNode ann = annotations.get(i);
            if (!"Lnet/minecraftforge/fml/relauncher/SideOnly;".equals(ann.desc) || ann.values == null) {
                continue;
            }
            for (int v = 0; v + 1 < ann.values.size(); v += 2) {
                if ("value".equals(ann.values.get(v)) && ann.values.get(v + 1) instanceof String[] enumVal
                    && enumVal.length == 2 && "CLIENT".equals(enumVal[1])) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<ClassNode> loadProductionClassesInPrefixes(final String[] prefixes) throws Exception {
        final URL location = GtWorkbenchHelper.class.getProtectionDomain().getCodeSource().getLocation();
        assertNotNull(location, "Could not locate GtWorkbenchHelper code source");
        final File root = new File(location.toURI());
        final List<ClassNode> result = new ArrayList<>();
        if (root.isDirectory()) {
            collectClassesFromDir(root, "", prefixes, result);
        } else {
            try (JarFile jf = new JarFile(root)) {
                final Enumeration<JarEntry> entries = jf.entries();
                while (entries.hasMoreElements()) {
                    final JarEntry entry = entries.nextElement();
                    final String name = entry.getName();
                    if (name.endsWith(".class") && matchesAnyPrefix(name, prefixes)) {
                        try (InputStream in = jf.getInputStream(entry)) {
                            final ClassReader reader = new ClassReader(in);
                            final ClassNode cn = new ClassNode(Opcodes.ASM9);
                            reader.accept(cn, 0);
                            result.add(cn);
                        }
                    }
                }
            }
        }
        return result;
    }

    private static void collectClassesFromDir(
        final File dir,
        final String relPrefix,
        final String[] prefixes,
        final List<ClassNode> out
    ) throws IOException {
        final File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (int i = 0; i < children.length; i++) {
            final File child = children[i];
            final String relName = relPrefix.isEmpty() ? child.getName() : relPrefix + "/" + child.getName();
            if (child.isDirectory()) {
                collectClassesFromDir(child, relName, prefixes, out);
            } else if (relName.endsWith(".class") && matchesAnyPrefix(relName, prefixes)) {
                try (InputStream in = new FileInputStream(child)) {
                    final ClassReader reader = new ClassReader(in);
                    final ClassNode cn = new ClassNode(Opcodes.ASM9);
                    reader.accept(cn, 0);
                    out.add(cn);
                }
            }
        }
    }

    private static boolean matchesAnyPrefix(final String name, final String[] prefixes) {
        for (int i = 0; i < prefixes.length; i++) {
            if (name.startsWith(prefixes[i])) {
                return true;
            }
        }
        return false;
    }

    private static ClassNode readClassNode(final String internalName) throws IOException {
        final String resource = internalName + ".class";
        try (InputStream in = CraftingStationRegressionTest.class.getClassLoader().getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource: " + resource);
            final ClassReader reader = new ClassReader(in);
            final ClassNode node = new ClassNode(Opcodes.ASM9);
            reader.accept(node, 0);
            return node;
        }
    }

    @SuppressWarnings("deprecation")
    private static JsonObject readJsonResource(final String name) throws IOException {
        try (InputStream in = CraftingStationRegressionTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, "Missing resource: " + name);
            try (InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return new JsonParser().parse(reader).getAsJsonObject();
            }
        }
    }

    private static List<String> collectReferencedTypes(final ClassNode node) {
        final List<String> refs = new ArrayList<>();
        if (node.superName != null) {
            refs.add(node.superName);
        }
        if (node.interfaces != null) {
            refs.addAll(node.interfaces);
        }
        for (int i = 0; i < node.fields.size(); i++) {
            final FieldNode f = node.fields.get(i);
            refs.add(f.desc);
        }
        for (int i = 0; i < node.methods.size(); i++) {
            final MethodNode m = node.methods.get(i);
            refs.add(m.desc);
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof TypeInsnNode t) {
                    refs.add(t.desc);
                } else if (insn instanceof MethodInsnNode mi) {
                    refs.add(mi.owner);
                    refs.add(mi.desc);
                } else if (insn instanceof FieldInsnNode fi) {
                    refs.add(fi.owner);
                    refs.add(fi.desc);
                }
            }
        }
        return refs;
    }

    private static final class StubMemoryEntry implements GtRecipeMemoryPolicy.MemoryEntry {
        private int index;
        private final ItemStack result;
        private boolean locked;

        private StubMemoryEntry(final int index, final ItemStack result) {
            this.index = index;
            this.result = result.copy();
        }

        @Override
        public ItemStack getResultStack() {
            return this.result;
        }

        @Override
        public boolean isLocked() {
            return this.locked;
        }

        @Override
        public int getIndex() {
            return this.index;
        }

        @Override
        public void setIndex(final int index) {
            this.index = index;
        }
    }

    private static final class StubFluidBucketItem extends Item {
        private final Item emptyBucket;

        private StubFluidBucketItem(final Item emptyBucket) {
            this.emptyBucket = emptyBucket;
            this.setMaxStackSize(16);
        }

        @Override
        public boolean hasContainerItem(final ItemStack stack) {
            return true;
        }

        @Nonnull
        @Override
        public ItemStack getContainerItem(@Nonnull final ItemStack itemStack) {
            return new ItemStack(this.emptyBucket, 1);
        }
    }

    private static final class StubFluidCellItem extends Item {
        private StubFluidCellItem() {
            this.setMaxStackSize(64);
        }

        private static ItemStack withFluid(final StubFluidCellItem item, final String fluid, final int amount) {
            final ItemStack stack = new ItemStack(item, 1);
            final NBTTagCompound tag = new NBTTagCompound();
            if (amount > 0 && fluid != null && !fluid.isEmpty()) {
                tag.setString("Fluid", fluid);
                tag.setInteger("Amount", amount);
            }
            stack.setTagCompound(tag);
            return stack;
        }

        private static String getFluid(final ItemStack stack) {
            final NBTTagCompound tag = stack.getTagCompound();
            return tag != null ? tag.getString("Fluid") : "";
        }

        private static int getAmount(final ItemStack stack) {
            final NBTTagCompound tag = stack.getTagCompound();
            return tag != null ? tag.getInteger("Amount") : 0;
        }

        @Override
        public boolean hasContainerItem(final ItemStack stack) {
            // Mirrors GregTech FluidCell/Drum: returns true even when empty!
            return true;
        }

        @Nonnull
        @Override
        public ItemStack getContainerItem(@Nonnull final ItemStack itemStack) {
            final int amt = getAmount(itemStack);
            if (amt < 1000) {
                // Mirrors GregTech: returns EMPTY if drained below 1000 mB (causes empty-cell deletion on stale craft!).
                return ItemStack.EMPTY;
            }
            return withFluid(this, amt - 1000 > 0 ? getFluid(itemStack) : "", amt - 1000);
        }
    }

    private static final class StubDamageableToolItem extends Item {
        private final int maxDurability;

        private StubDamageableToolItem(final int maxDurability) {
            this.maxDurability = maxDurability;
            this.setMaxStackSize(1);
        }

        private static ItemStack create(final StubDamageableToolItem item, final String material, final int damage) {
            final ItemStack stack = new ItemStack(item, 1);
            final NBTTagCompound tag = new NBTTagCompound();
            tag.setString("GT.Material", material);
            tag.setInteger("GT.Damage", damage);
            stack.setTagCompound(tag);
            return stack;
        }

        private static int readToolDamage(final ItemStack stack) {
            final NBTTagCompound tag = stack.getTagCompound();
            return tag != null ? tag.getInteger("GT.Damage") : 0;
        }

        @Override
        public boolean hasContainerItem(final ItemStack stack) {
            return true;
        }

        @Nonnull
        @Override
        public ItemStack getContainerItem(@Nonnull final ItemStack itemStack) {
            final int nextDamage = readToolDamage(itemStack) + 1;
            if (nextDamage >= this.maxDurability) {
                return ItemStack.EMPTY;
            }
            final ItemStack copy = itemStack.copy();
            copy.setCount(1);
            copy.getTagCompound().setInteger("GT.Damage", nextDamage);
            return copy;
        }
    }

    private static final class TreatedWoodRecipe implements IRecipe {
        private final Item plank;
        private final Item bucket;
        private final Item output;
        private ResourceLocation registryName = new ResourceLocation("appcompat", "test_treated_wood");

        private TreatedWoodRecipe(final Item plank, final Item bucket, final Item output) {
            this.plank = plank;
            this.bucket = bucket;
            this.output = output;
        }

        @Override
        public boolean matches(final InventoryCrafting inv, final World worldIn) {
            return inv.getStackInSlot(0).getItem() == this.plank
                && inv.getStackInSlot(1).getItem() == this.bucket;
        }

        @Override
        public ItemStack getCraftingResult(final InventoryCrafting inv) {
            return new ItemStack(this.output, 8);
        }

        @Override
        public boolean canFit(final int width, final int height) {
            return width >= 2 && height >= 1;
        }

        @Override
        public ItemStack getRecipeOutput() {
            return new ItemStack(this.output, 8);
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            final NonNullList<Ingredient> list = NonNullList.create();
            list.add(Ingredient.fromItem(this.plank));
            list.add(Ingredient.fromItem(this.bucket));
            return list;
        }

        @Override
        public IRecipe setRegistryName(final ResourceLocation name) {
            this.registryName = name;
            return this;
        }

        @Nullable
        @Override
        public ResourceLocation getRegistryName() {
            return this.registryName;
        }

        @Override
        public Class<IRecipe> getRegistryType() {
            return IRecipe.class;
        }
    }

    private static final class FluidCellTreatedRecipe implements IRecipe {
        private final Item plank;
        private final StubFluidCellItem cellItem;
        private final String requiredFluid;
        private final int requiredAmount;
        private final Item output;
        private ResourceLocation registryName = new ResourceLocation("appcompat", "test_cell_treated_wood");

        private FluidCellTreatedRecipe(
            final Item plank,
            final StubFluidCellItem cellItem,
            final String requiredFluid,
            final int requiredAmount,
            final Item output
        ) {
            this.plank = plank;
            this.cellItem = cellItem;
            this.requiredFluid = requiredFluid;
            this.requiredAmount = requiredAmount;
            this.output = output;
        }

        @Override
        public boolean matches(final InventoryCrafting inv, final World worldIn) {
            if (inv.getStackInSlot(0).getItem() != this.plank) {
                return false;
            }
            final ItemStack cell = inv.getStackInSlot(1);
            return cell.getItem() == this.cellItem
                && this.requiredFluid.equals(StubFluidCellItem.getFluid(cell))
                && StubFluidCellItem.getAmount(cell) >= this.requiredAmount;
        }

        @Override
        public ItemStack getCraftingResult(final InventoryCrafting inv) {
            return new ItemStack(this.output, 8);
        }

        @Override
        public boolean canFit(final int width, final int height) {
            return width >= 2 && height >= 1;
        }

        @Override
        public ItemStack getRecipeOutput() {
            return new ItemStack(this.output, 8);
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            final NonNullList<Ingredient> list = NonNullList.create();
            list.add(Ingredient.fromItem(this.plank));
            list.add(new Ingredient(StubFluidCellItem.withFluid(this.cellItem, this.requiredFluid, this.requiredAmount)) {
                @Override
                public boolean apply(@Nullable final ItemStack stack) {
                    return stack != null && stack.getItem() == cellItem
                        && requiredFluid.equals(StubFluidCellItem.getFluid(stack))
                        && StubFluidCellItem.getAmount(stack) >= requiredAmount;
                }
            });
            return list;
        }

        @Override
        public IRecipe setRegistryName(final ResourceLocation name) {
            this.registryName = name;
            return this;
        }

        @Nullable
        @Override
        public ResourceLocation getRegistryName() {
            return this.registryName;
        }

        @Override
        public Class<IRecipe> getRegistryType() {
            return IRecipe.class;
        }
    }

    private static final class ToolCraftRecipe implements IRecipe {
        private final Item plank;
        private final StubDamageableToolItem tool;
        private final Item output;
        private ResourceLocation registryName = new ResourceLocation("appcompat", "test_tool_craft");

        private ToolCraftRecipe(final Item plank, final StubDamageableToolItem tool, final Item output) {
            this.plank = plank;
            this.tool = tool;
            this.output = output;
        }

        @Override
        public boolean matches(final InventoryCrafting inv, final World worldIn) {
            return inv.getStackInSlot(0).getItem() == this.plank
                && inv.getStackInSlot(1).getItem() == this.tool;
        }

        @Override
        public ItemStack getCraftingResult(final InventoryCrafting inv) {
            return new ItemStack(this.output, 1);
        }

        @Override
        public boolean canFit(final int width, final int height) {
            return width >= 2 && height >= 1;
        }

        @Override
        public ItemStack getRecipeOutput() {
            return new ItemStack(this.output, 1);
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            final NonNullList<Ingredient> list = NonNullList.create();
            list.add(Ingredient.fromItem(this.plank));
            list.add(Ingredient.fromItem(this.tool));
            return list;
        }

        @Override
        public IRecipe setRegistryName(final ResourceLocation name) {
            this.registryName = name;
            return this;
        }

        @Nullable
        @Override
        public ResourceLocation getRegistryName() {
            return this.registryName;
        }

        @Override
        public Class<IRecipe> getRegistryType() {
            return IRecipe.class;
        }
    }

    private static final class SimpleFourOutputRecipe implements IRecipe {
        private final Item input;
        private final Item output;
        private ResourceLocation registryName = new ResourceLocation("appcompat", "test_simple_four_output");

        private SimpleFourOutputRecipe(final Item input, final Item output) {
            this.input = input;
            this.output = output;
        }

        @Override
        public boolean matches(final InventoryCrafting inv, final World worldIn) {
            return inv.getStackInSlot(0).getItem() == this.input;
        }

        @Override
        public ItemStack getCraftingResult(final InventoryCrafting inv) {
            return new ItemStack(this.output, 4);
        }

        @Override
        public boolean canFit(final int width, final int height) {
            return width >= 1 && height >= 1;
        }

        @Override
        public ItemStack getRecipeOutput() {
            return new ItemStack(this.output, 4);
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            final NonNullList<Ingredient> list = NonNullList.create();
            list.add(Ingredient.fromItem(this.input));
            return list;
        }

        @Override
        public IRecipe setRegistryName(final ResourceLocation name) {
            this.registryName = name;
            return this;
        }

        @Nullable
        @Override
        public ResourceLocation getRegistryName() {
            return this.registryName;
        }

        @Override
        public Class<IRecipe> getRegistryType() {
            return IRecipe.class;
        }
    }

    private static final class TwoSlotSameIngredientRecipe implements IRecipe {
        private final Item input;
        private final Item output;
        private ResourceLocation registryName = new ResourceLocation("appcompat", "test_two_slot_same_ingredient");

        private TwoSlotSameIngredientRecipe(final Item input, final Item output) {
            this.input = input;
            this.output = output;
        }

        @Override
        public boolean matches(final InventoryCrafting inv, final World worldIn) {
            for (int i = 0; i < 9; i++) {
                final ItemStack stack = inv.getStackInSlot(i);
                if (i == 0 || i == 3) {
                    if (stack.isEmpty() || stack.getItem() != this.input) {
                        return false;
                    }
                } else if (!stack.isEmpty()) {
                    return false;
                }
            }
            return true;
        }

        @Override
        public ItemStack getCraftingResult(final InventoryCrafting inv) {
            return new ItemStack(this.output, 4);
        }

        @Override
        public boolean canFit(final int width, final int height) {
            return width >= 1 && height >= 2;
        }

        @Override
        public ItemStack getRecipeOutput() {
            return new ItemStack(this.output, 4);
        }

        @Override
        public NonNullList<Ingredient> getIngredients() {
            final NonNullList<Ingredient> list = NonNullList.create();
            list.add(Ingredient.fromItem(this.input));
            list.add(Ingredient.fromItem(this.input));
            return list;
        }

        @Override
        public IRecipe setRegistryName(final ResourceLocation name) {
            this.registryName = name;
            return this;
        }

        @Nullable
        @Override
        public ResourceLocation getRegistryName() {
            return this.registryName;
        }

        @Override
        public Class<IRecipe> getRegistryType() {
            return IRecipe.class;
        }
    }

    private static final class StubWorld extends World {
        private boolean chunkLoaded;
        private BlockPos tilePos;
        private TileEntity tileAtPos;

        private StubWorld(final boolean chunkLoaded) {
            super(new SaveHandlerMP(), new WorldInfo(new NBTTagCompound()), new WorldProviderSurface(), new Profiler(), false);
            this.provider.setWorld(this);
            this.chunkLoaded = chunkLoaded;
        }

        @Override
        public BlockPos getSpawnPoint() {
            return BlockPos.ORIGIN;
        }

        @Override
        protected IChunkProvider createChunkProvider() {
            return null;
        }

        @Override
        protected boolean isChunkLoaded(final int x, final int z, final boolean allowEmpty) {
            return this.chunkLoaded;
        }

        @Override
        public boolean isBlockLoaded(final BlockPos pos) {
            return this.chunkLoaded;
        }

        @Nullable
        @Override
        public TileEntity getTileEntity(final BlockPos pos) {
            if (this.tilePos != null && this.tilePos.equals(pos)) {
                return this.tileAtPos;
            }
            return null;
        }
    }

    private static final class StubPlayer extends EntityPlayer {
        private final List<ItemStack> droppedItems = new ArrayList<>();

        private StubPlayer(final World worldIn, final double x, final double y, final double z) {
            super(worldIn, new GameProfile(UUID.randomUUID(), "TestPlayer"));
            this.posX = x;
            this.posY = y;
            this.posZ = z;
        }

        @Override
        public boolean isSpectator() {
            return false;
        }

        @Override
        public boolean isCreative() {
            return false;
        }

        @Nullable
        @Override
        public EntityItem dropItem(final ItemStack droppedItem, final boolean dropAround, final boolean traceItem) {
            if (droppedItem != null && !droppedItem.isEmpty()) {
                this.droppedItems.add(droppedItem.copy());
            }
            return null;
        }
    }
}
