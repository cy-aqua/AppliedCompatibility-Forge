package github.formlessdragon.appcompat.bridge.craftingstation;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.IItemHandlerModifiable;

/**
 * Pure-Java NBT-aware {@link ItemStack} key (ignoring stack count) and shared bridge interfaces for
 * the GregTech #2901 Crafting Station session-isolated fixes (item:144 / Bug 28).
 * <p>
 * Uses zero fastutil types and zero Java Stream APIs so it is safe across ShadowJar fastutil
 * relocation and {@code verifyNoJavaStreams}.
 */
public final class GtWorkbenchContracts {

    private GtWorkbenchContracts() {
    }

    /**
     * Count-independent, NBT- and capability-aware key for matching {@link ItemStack}s without
     * relying on GregTech's NBT-blind {@code ItemStackHashStrategy} or fastutil maps.
     */
    public static final class StackKey {

        private final ItemStack exemplar;
        private final int hashCode;

        private StackKey(final ItemStack exemplar) {
            final ItemStack copy = exemplar.copy();
            copy.setCount(1);
            this.exemplar = copy;
            int h = System.identityHashCode(copy.getItem());
            h = 31 * h + copy.getMetadata();
            final NBTTagCompound tag = copy.getTagCompound();
            h = 31 * h + (tag != null ? tag.hashCode() : 0);
            this.hashCode = h;
        }

        public static StackKey of(final ItemStack stack) {
            if (stack == null || stack.isEmpty()) {
                return null;
            }
            return new StackKey(stack);
        }

        public static boolean matches(final ItemStack a, final ItemStack b) {
            if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
                return false;
            }
            if (a.getItem() != b.getItem() || a.getMetadata() != b.getMetadata()) {
                return false;
            }
            if (a.hasTagCompound() != b.hasTagCompound()) {
                return false;
            }
            if (a.hasTagCompound()) {
                final NBTTagCompound tagA = a.getTagCompound();
                final NBTTagCompound tagB = b.getTagCompound();
                if (tagA == null ? tagB != null : !tagA.equals(tagB)) {
                    return false;
                }
            }
            return a.areCapsCompatible(b);
        }

        public ItemStack copySingle() {
            return this.exemplar.copy();
        }

        @Override
        public int hashCode() {
            return this.hashCode;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof StackKey other)) {
                return false;
            }
            return matches(this.exemplar, other.exemplar);
        }
    }

    /**
     * Bridge interface implemented by {@code MixinMetaTileEntityWorkbench}.
     */
    public interface WorkbenchBridge {
        void appcompat$markWorkbenchDirty();

        int appcompat$getNeighborRevision();

        IItemHandlerModifiable appcompat$getLiveAvailableHandlers();

        Object appcompat$getActiveBuildLogic();

        Object appcompat$getActiveBuildMemory();
    }

    /**
     * Bridge interface implemented by {@code MixinCraftingRecipeLogic}.
     */
    public interface RecipeLogicBridge {
        void appcompat$bindWorkbench(WorkbenchBridge workbench);

        ItemStack appcompat$performRecipeAndGetOutput(EntityPlayer player);

        ItemStack appcompat$getLastCraftedOutput();

        IRecipe appcompat$getCachedRecipeSafe();

        InventoryCrafting appcompat$getCraftingMatrixSafe();

        void appcompat$refreshAvailabilityNow();

        boolean appcompat$hasValidRecipeAndOutput();
    }

    /**
     * Bridge interface implemented by {@code MixinCraftingRecipeMemory}.
     */
    public interface RecipeMemoryBridge {
        void appcompat$bindBacking(Object canonicalMemory, WorkbenchBridge workbench);

        int appcompat$getRevision();

        void appcompat$bumpRevision();

        void appcompat$markDirty();

        void appcompat$syncFullNow();

        Object[] appcompat$getMemorizedRecipesArray();

        void appcompat$ensureWorkbenchBound(WorkbenchBridge workbench);

        int appcompat$getLocalRevision();

        int appcompat$incrementLocalRevision();

        void appcompat$markLocalDirty();
    }

    /**
     * Bridge interface implemented by {@code MixinMemorizedRecipe} so callers never reference or
     * cast to the {@code @Mixin} class at runtime.
     */
    public interface MemorizedRecipeBridge extends GtRecipeMemoryPolicy.MemoryEntry {
        void appcompat$initialize(ItemStack result);

        void appcompat$updateCraftingMatrix(IItemHandler matrix);
    }

    /**
     * Bridge interface implemented by {@code MixinCraftingInputSlotSH}.
     */
    public interface InputSlotSyncBridge {
        void appcompat$bindWorkbench(WorkbenchBridge workbench);
    }

    /**
     * Bridge interface implemented by {@code MixinCraftingOutputMS}.
     */
    public interface OutputSlotBridge {
        void appcompat$rebindSession(Object sessionLogic, Object sessionMemory);

        void appcompat$notifyRecipePerformed(ItemStack craftedStack);
    }
}
