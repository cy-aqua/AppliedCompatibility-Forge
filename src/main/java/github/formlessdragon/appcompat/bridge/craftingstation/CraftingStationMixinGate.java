package github.formlessdragon.appcompat.bridge.craftingstation;

import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Loader;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * Late-phase gate for the Crafting Station compatibility and bugfix mixins (item:144 / Bug 28).
 * <p>
 * Keeps zero hard references to GregTech, ModularUI, CraftingStation, or client-only classes so
 * dedicated servers and minimal installations (e.g. stage3b without GregTech or CraftingStation)
 * can discover late mixins safely without {@code NoClassDefFoundError}.
 */
public final class CraftingStationMixinGate {

    public static final String GREGTECH_MOD_ID = "gregtech";
    public static final String MODULARUI_MOD_ID = "modularui";
    public static final String CRAFTING_STATION_MOD_ID = "craftingstation";

    public static final String GT_WORKBENCH_MIXIN_CONFIG = "appcompat.gtworkbench.mixin.json";
    public static final String CRAFTING_STATION_MIXIN_CONFIG = "appcompat.craftingstation.mixin.json";

    public static final String CS_SCREEN_MIXIN_CLASS =
        "github.formlessdragon.appcompat.mixin.craftingstation.MixinCraftingStationScreen";
    public static final String GT_RECIPE_MEMORY_SLOT_MIXIN_CLASS =
        "github.formlessdragon.appcompat.mixin.gtworkbench.MixinRecipeMemorySlot";

    private static volatile Predicate<String> modLoadedPredicateOverride;
    private static volatile BooleanSupplier clientSideSupplierOverride;

    private CraftingStationMixinGate() {
    }

    public static void setModLoadedPredicateForTesting(final Predicate<String> predicate) {
        modLoadedPredicateOverride = predicate;
    }

    public static void setClientSideSupplierForTesting(final BooleanSupplier supplier) {
        clientSideSupplierOverride = supplier;
    }

    public static boolean isModLoaded(final String modId) {
        if (modId == null || modId.isEmpty()) {
            return false;
        }
        final Predicate<String> override = modLoadedPredicateOverride;
        if (override != null) {
            try {
                return override.test(modId);
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return Loader.isModLoaded(modId);
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean isGregTechLoaded() {
        return isModLoaded(GREGTECH_MOD_ID);
    }

    public static boolean isModularUiLoaded() {
        return isModLoaded(MODULARUI_MOD_ID);
    }

    public static boolean isCraftingStationLoaded() {
        return isModLoaded(CRAFTING_STATION_MOD_ID);
    }

    public static boolean isClientSide() {
        final BooleanSupplier override = clientSideSupplierOverride;
        if (override != null) {
            try {
                return override.getAsBoolean();
            } catch (final Throwable ignored) {
                return false;
            }
        }
        try {
            return FMLCommonHandler.instance().getSide().isClient();
        } catch (final Throwable ignored) {
            return false;
        }
    }

    public static boolean shouldQueueGregTechConfig() {
        return isGregTechLoaded() && isModularUiLoaded();
    }

    public static boolean shouldQueueCraftingStationConfig() {
        return isCraftingStationLoaded();
    }

    public static boolean shouldQueueConfig(final String mixinConfig) {
        if (GT_WORKBENCH_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueGregTechConfig();
        }
        if (CRAFTING_STATION_MIXIN_CONFIG.equals(mixinConfig)) {
            return shouldQueueCraftingStationConfig();
        }
        return false;
    }

    public static boolean shouldApplyGtWorkbenchMixin(final String targetClassName, final String mixinClassName) {
        if (mixinClassName == null || !mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.gtworkbench.")) {
            return false;
        }
        if (GT_RECIPE_MEMORY_SLOT_MIXIN_CLASS.equals(mixinClassName)) {
            return isClientSide() && shouldQueueGregTechConfig();
        }
        return shouldQueueGregTechConfig();
    }

    public static boolean shouldApplyCraftingStationMixin(final String targetClassName, final String mixinClassName) {
        if (mixinClassName == null || !mixinClassName.startsWith("github.formlessdragon.appcompat.mixin.craftingstation.")) {
            return false;
        }
        if (CS_SCREEN_MIXIN_CLASS.equals(mixinClassName)) {
            return isClientSide() && shouldQueueCraftingStationConfig();
        }
        return shouldQueueCraftingStationConfig();
    }
}
