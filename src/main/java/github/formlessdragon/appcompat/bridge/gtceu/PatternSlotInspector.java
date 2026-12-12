package github.formlessdragon.appcompat.bridge.gtceu;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Shared inspection and notification helpers for GTLite's pattern input hatch and mirror mixins.
 * <p>
 * Keeping the helper logic outside the mixin classes avoids Mixin method-overwrite collisions when
 * multiple mixins target {@code PartMachineMECraftingPatternInputHatch}, and lets unit tests cover
 * the slot, mirror, and shared-controller logic directly.
 */
public final class PatternSlotInspector {

    private PatternSlotInspector() {
    }

    /** Returns the target hatch's {@code internalInventory} slot array, or {@code null} if absent. */
    public static Object[] slotsOf(Object hatch) {
        if (hatch == null) {
            return null;
        }
        for (Class<?> type = hatch.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField("internalInventory");
                field.setAccessible(true);
                Object value = field.get(hatch);
                return value instanceof Object[] slots ? slots : null;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep looking up the class hierarchy.
            }
        }
        return null;
    }

    /**
     * Returns {@code true} only when at least one pattern slot holds a real non-empty item stack or
     * positive fluid stack. Ignores {@link ItemStack#EMPTY} placeholders left behind by
     * {@code DynamicNotifiableItemStackHandler.extractItem} so idle hatches do not rescan forever.
     */
    public static boolean anySlotHoldsMaterial(Object hatch) {
        Object[] slots = slotsOf(hatch);
        if (slots == null) {
            return false;
        }
        for (Object slot : slots) {
            if (slotHoldsMaterial(slot)) {
                return true;
            }
        }
        return false;
    }

    public static boolean slotHoldsMaterial(Object slot) {
        if (slot == null) {
            return false;
        }
        try {
            Object items = slot.getClass().getMethod("getItemInventory").invoke(slot);
            if (items instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof ItemStack stack && !stack.isEmpty()) {
                        return true;
                    }
                }
            }
            Object fluids = slot.getClass().getMethod("getFluidInventory").invoke(slot);
            if (fluids instanceof List<?> list) {
                for (Object entry : list) {
                    if (entry instanceof FluidStack fluid && fluid.amount > 0) {
                        return true;
                    }
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // A slot without those accessors holds no material for this check.
        }
        return false;
    }

    /** Returns {@code true} when a pattern input mirror is bound to a master that holds material. */
    public static boolean mirrorMasterHoldsMaterial(Object mirror) {
        if (mirror == null) {
            return false;
        }
        try {
            Object master = mirror.getClass().getMethod("getMaster").invoke(mirror);
            return master != null && anySlotHoldsMaterial(master);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    /**
     * Counts unique valid controllers attached to this hatch and all of its bound mirrors, including
     * controllers tracked via {@link SharedControllerAccess}, and how many of them are formed and
     * enabled.
     *
     * @return {@code {validControllers, readyControllers}}
     */
    public static int[] countControllers(Object hatch) {
        IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        collectPartControllers(hatch, seen);
        if (hatch != null) {
            try {
                Object mirrors = hatch.getClass().getMethod("getMirrors").invoke(hatch);
                if (mirrors instanceof List<?> list) {
                    for (Object mirror : list) {
                        collectPartControllers(mirror, seen);
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // No mirror list: the hatch controllers alone decide.
            }
        }

        int total = 0;
        int ready = 0;
        for (Object controller : seen.keySet()) {
            total++;
            if (isControllerReady(controller)) {
                ready++;
            }
        }
        return new int[] { total, ready };
    }

    private static void collectPartControllers(Object part, IdentityHashMap<Object, Boolean> seen) {
        if (part == null) {
            return;
        }
        if (part instanceof SharedControllerAccess access) {
            SharedControllerTracker trackers = access.appcompat$trackers();
            if (trackers != null) {
                for (Object tracked : trackers.controllers()) {
                    if (isControllerValid(tracked)) {
                        seen.put(tracked, Boolean.TRUE);
                    }
                }
            }
        }
        Object direct = controllerOf(part);
        if (isControllerValid(direct)) {
            seen.put(direct, Boolean.TRUE);
        }
    }

    /**
     * Returns {@code false} when a controller explicitly reports itself invalid (broken or unloaded)
     * so stale references can never cause a false push refusal.
     */
    public static boolean isControllerValid(Object controller) {
        if (controller == null) {
            return false;
        }
        Boolean valid = callBooleanOrNull(controller, "isValid");
        return valid == null || valid;
    }

    public static boolean isControllerReady(Object controller) {
        if (!isControllerValid(controller)) {
            return false;
        }
        return callBooleanOrDefault(controller, "isWorkingEnabled", true)
            && formationAllows(controller);
    }

    /**
     * Notifies every additional tracked controller on a shared hatch or mirror whenever new order
     * inputs arrive, since vanilla GTLite only notifies the single {@code getController()} field.
     */
    public static void notifyTrackedControllers(Object part, boolean clearCache) {
        if (!(part instanceof SharedControllerAccess access)) {
            return;
        }
        SharedControllerTracker trackers = access.appcompat$trackers();
        if (trackers == null || trackers.size() <= 1) {
            return;
        }
        Object primary = controllerOf(part);
        Object importItems = readField(part, "importItems");
        for (Object controller : trackers.controllers()) {
            if (controller == null || controller == primary || !isControllerValid(controller)) {
                continue;
            }
            if (clearCache) {
                clearDualInputCache(controller);
            }
            if (importItems != null) {
                try {
                    controller.getClass().getMethod("addNotifiedInput", Object.class).invoke(controller, importItems);
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // Controller does not accept input notifications.
                }
            }
        }
    }

    private static void clearDualInputCache(Object controller) {
        Object workable;
        try {
            workable = controller.getClass().getMethod("getRecipeMapWorkable").invoke(controller);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return;
        }
        if (workable == null) {
            return;
        }
        // GTLite's MixinMultiblockRecipeLogic implements SingletonDualInputAdapter.clearInventoryRecipeCache()
        // at runtime on MultiblockRecipeLogic; invoke it when present.
        try {
            workable.getClass().getMethod("clearInventoryRecipeCache").invoke(workable);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Non-GTLite recipe logic without SingletonDualInputAdapter.
        }
        // Also reset GTCEu AbstractRecipeLogic / MultiblockRecipeLogic input-invalidation state so a
        // shared controller whose previous scan marked invalidInputsForRecipes=true or cached an
        // invalidated distinct bus reliably re-checks on its next tick.
        writeBooleanField(workable, "invalidInputsForRecipes", false);
        Object invalidated = readField(workable, "invalidatedInputList");
        if (invalidated instanceof List<?> list) {
            try {
                list.clear();
            } catch (RuntimeException ignored) {
                // Ignore unmodifiable lists.
            }
        }
        if (!callBooleanOrDefault(workable, "isActive", true)) {
            writeField(workable, "previousRecipe", null);
        }
    }

    private static void writeBooleanField(Object target, String name, boolean value) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.setBoolean(target, value);
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep searching superclasses.
            }
        }
    }

    private static void writeField(Object target, String name, Object value) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep searching superclasses.
            }
        }
    }

    private static Object readField(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep searching superclasses.
            }
        }
        return null;
    }

    private static Object controllerOf(Object part) {
        try {
            return part.getClass().getMethod("getController").invoke(part);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static boolean formationAllows(Object controller) {
        Boolean formed = callBooleanOrNull(controller, "isFormed");
        if (formed == null) {
            formed = callBooleanOrNull(controller, "isStructureFormed");
        }
        return formed == null || formed;
    }

    private static boolean callBooleanOrDefault(Object target, String name, boolean fallback) {
        Boolean value = callBooleanOrNull(target, name);
        return value == null ? fallback : value;
    }

    private static Boolean callBooleanOrNull(Object target, String name) {
        try {
            Object value = target.getClass().getMethod(name).invoke(target);
            return value instanceof Boolean flag ? flag : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }
}
