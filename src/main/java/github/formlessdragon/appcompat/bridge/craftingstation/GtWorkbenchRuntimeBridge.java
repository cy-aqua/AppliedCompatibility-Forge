package github.formlessdragon.appcompat.bridge.craftingstation;

import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.SlotGroup;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.WorkbenchBridge;
import gregtech.common.inventory.handlers.SingleItemStackHandler;
import gregtech.common.inventory.handlers.ToolItemStackHandler;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import net.minecraft.inventory.Slot;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Non-mixin runtime helpers for GregTech #2901 {@code MetaTileEntityWorkbench},
 * {@code CraftingOutputSlot$CraftingSlotSH}, and {@code CraftingRecipeMemory} (item:144).
 * <p>
 * Lives outside any mixin package so transformed target classes can freely instantiate handlers,
 * refresh shift-click destination slots, and construct {@link CraftingRecipeMemory.MemorizedRecipe}
 * instances without ever touching a {@code @Mixin} class or generating inner classes inside a mixin
 * package.
 */
public final class GtWorkbenchRuntimeBridge {

    public static final String PLAYER_INVENTORY_GROUP_NAME = "player_inventory";

    private static volatile Constructor<CraftingRecipeMemory.MemorizedRecipe> memorizedRecipeCtor;

    private GtWorkbenchRuntimeBridge() {
    }

    public static boolean isPlayerInventorySlot(@Nullable final ModularSlot slot) {
        if (slot == null) {
            return false;
        }
        final SlotGroup group = slot.getSlotGroup();
        if (group != null && PLAYER_INVENTORY_GROUP_NAME.equals(group.getName())) {
            return true;
        }
        return PLAYER_INVENTORY_GROUP_NAME.equals(slot.getSlotGroupName());
    }

    /**
     * Dedicated-server-safe enabled check for {@link ModularSlot}.
     * <p>
     * Invokes {@code ModularSlot.func_111238_b()} directly on {@link ModularSlot} (which is NOT
     * {@code @SideOnly(Side.CLIENT)}), matching GregTech #2901's own {@code CraftingSlotSH}
     * bytecode. Never resolves against {@code net.minecraft.inventory.Slot.isEnabled()} /
     * {@code func_111238_b}, which is {@code @SideOnly(Side.CLIENT)} and stripped by FML on
     * dedicated servers.
     */
    public static boolean isSlotEnabled(@Nullable final ModularSlot slot) {
        return slot != null && slot.func_111238_b();
    }

    /**
     * Collects all shift-transferable {@link ModularSlot}s from {@code slotGroups} sorted by
     * {@link SlotGroup#getShiftClickPriority()} ascending, then moves {@code player_inventory}
     * slots ahead of workbench/tool/connected slots (H10).
     * <p>
     * Uses zero Java Streams and zero fastutil collections.
     */
    public static List<ModularSlot> collectShiftClickSlotsPlayerFirst(
        @Nullable final Collection<SlotGroup> slotGroups
    ) {
        if (slotGroups == null || slotGroups.isEmpty()) {
            return new ArrayList<>();
        }
        final List<SlotGroup> eligible = new ArrayList<>();
        for (final SlotGroup group : slotGroups) {
            if (group != null && group.allowShiftTransfer()) {
                eligible.add(group);
            }
        }
        eligible.sort((a, b) -> Integer.compare(a.getShiftClickPriority(), b.getShiftClickPriority()));

        final List<ModularSlot> collected = new ArrayList<>();
        final IdentityHashMap<ModularSlot, Boolean> seen = new IdentityHashMap<>();
        for (int i = 0; i < eligible.size(); i++) {
            final List<Slot> groupSlots = eligible.get(i).getSlots();
            if (groupSlots == null) {
                continue;
            }
            for (int j = 0; j < groupSlots.size(); j++) {
                final Slot s = groupSlots.get(j);
                if (s instanceof ModularSlot ms && seen.put(ms, Boolean.TRUE) == null) {
                    collected.add(ms);
                }
            }
        }
        return GtWorkbenchHelper.orderShiftClickSlotsPlayerFirst(
            collected,
            GtWorkbenchRuntimeBridge::isPlayerInventorySlot
        );
    }

    /**
     * Rebuilds {@code target} from {@code syncManager.getSlotGroups()} with {@code player_inventory}
     * ordered first.
     * <p>
     * ModularUI registers {@code player:0..35} after {@code WidgetTree.collectSyncValues} using
     * string-based {@code slotGroup("player_inventory")} late binding, so {@code PlayerSlotGroup}
     * is still empty during {@code CraftingSlotSH.init}. Calling this on panel open and lazily
     * before shift-click ensures all 36 player inventory slots are included and prioritized first.
     */
    public static void refreshShiftClickSlots(
        @Nullable final PanelSyncManager syncManager,
        @Nullable final List<ModularSlot> target
    ) {
        if (target == null) {
            return;
        }
        if (syncManager != null) {
            final List<ModularSlot> rebuilt = collectShiftClickSlotsPlayerFirst(syncManager.getSlotGroups());
            if (!rebuilt.isEmpty()) {
                target.clear();
                target.addAll(rebuilt);
                return;
            }
        }
        if (!target.isEmpty()) {
            final List<ModularSlot> reordered = GtWorkbenchHelper.orderShiftClickSlotsPlayerFirst(
                target,
                GtWorkbenchRuntimeBridge::isPlayerInventorySlot
            );
            target.clear();
            target.addAll(reordered);
        }
    }

    public static SingleItemStackHandler createDirtyMarkingCraftingGrid(
        final int size,
        @Nullable final WorkbenchBridge bridge
    ) {
        return new DirtyMarkingSingleItemStackHandler(size, bridge);
    }

    public static ToolItemStackHandler createDirtyMarkingToolInventory(
        final int size,
        @Nullable final WorkbenchBridge bridge
    ) {
        return new DirtyMarkingToolItemStackHandler(size, bridge);
    }

    public static CraftingRecipeMemory.MemorizedRecipe createMemorizedRecipe(final int slotIndex) {
        try {
            Constructor<CraftingRecipeMemory.MemorizedRecipe> ctor = memorizedRecipeCtor;
            if (ctor == null) {
                ctor = CraftingRecipeMemory.MemorizedRecipe.class.getDeclaredConstructor(int.class);
                ctor.setAccessible(true);
                memorizedRecipeCtor = ctor;
            }
            return ctor.newInstance(Integer.valueOf(slotIndex));
        } catch (final ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to construct GregTech MemorizedRecipe for slot " + slotIndex, e);
        }
    }

    private static final class DirtyMarkingSingleItemStackHandler extends SingleItemStackHandler {

        @Nullable
        private final WorkbenchBridge bridge;

        private DirtyMarkingSingleItemStackHandler(final int size, @Nullable final WorkbenchBridge bridge) {
            super(size);
            this.bridge = bridge;
        }

        @Override
        protected void onContentsChanged(final int slot) {
            super.onContentsChanged(slot);
            if (this.bridge != null) {
                this.bridge.appcompat$markWorkbenchDirty();
            }
        }
    }

    private static final class DirtyMarkingToolItemStackHandler extends ToolItemStackHandler {

        @Nullable
        private final WorkbenchBridge bridge;

        private DirtyMarkingToolItemStackHandler(final int size, @Nullable final WorkbenchBridge bridge) {
            super(size);
            this.bridge = bridge;
        }

        @Override
        protected void onContentsChanged(final int slot) {
            super.onContentsChanged(slot);
            if (this.bridge != null) {
                this.bridge.appcompat$markWorkbenchDirty();
            }
        }
    }
}
