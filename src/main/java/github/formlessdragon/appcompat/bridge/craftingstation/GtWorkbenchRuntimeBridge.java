package github.formlessdragon.appcompat.bridge.craftingstation;

import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.WorkbenchBridge;
import gregtech.common.inventory.handlers.SingleItemStackHandler;
import gregtech.common.inventory.handlers.ToolItemStackHandler;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;

/**
 * Non-mixin runtime helpers for GregTech #2901 {@code MetaTileEntityWorkbench} and
 * {@code CraftingRecipeMemory} (item:144).
 * <p>
 * Lives outside any mixin package so transformed target classes can freely instantiate handlers
 * and construct {@link CraftingRecipeMemory.MemorizedRecipe} instances without ever touching a
 * {@code @Mixin} class or generating inner classes inside a mixin package.
 */
public final class GtWorkbenchRuntimeBridge {

    private static volatile Constructor<CraftingRecipeMemory.MemorizedRecipe> memorizedRecipeCtor;

    private GtWorkbenchRuntimeBridge() {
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
