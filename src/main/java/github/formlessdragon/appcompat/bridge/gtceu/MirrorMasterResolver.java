package github.formlessdragon.appcompat.bridge.gtceu;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.util.text.TextFormatting;
import net.minecraft.world.World;
import net.minecraftforge.items.IItemHandler;

import java.lang.reflect.Field;

/**
 * Resolves the bound master state of a {@code PartMachineMECraftingPatternInputMirror} without
 * loading unloaded chunks, distinguishing unbound mirrors, unloaded master chunks, missing/broken
 * masters, and live valid masters.
 */
public final class MirrorMasterResolver {

    public static final String LANG_UNBOUND = "appcompat.pattern_hatch.mirror.error.unbound";
    public static final String LANG_UNLOADED = "appcompat.pattern_hatch.mirror.error.unloaded";
    public static final String LANG_MISSING = "appcompat.pattern_hatch.mirror.error.missing";

    public enum Status {
        UNBOUND,
        CHUNK_UNLOADED,
        MASTER_MISSING,
        VALID
    }

    public record Resolution(
        Status status,
        Object master,
        BlockPos masterPos,
        int dimensionId
    ) {
        public boolean isValid() {
            return status == Status.VALID && master != null;
        }
    }

    private MirrorMasterResolver() {
    }

    /**
     * Pure classification helper for deterministic unit testing of all 4 mirror states.
     */
    public static Status classify(boolean isMasterInit, boolean chunkLoaded, Object master, boolean masterValid) {
        if (!isMasterInit) {
            return Status.UNBOUND;
        }
        if (!chunkLoaded) {
            return Status.CHUNK_UNLOADED;
        }
        if (master == null || !masterValid) {
            return Status.MASTER_MISSING;
        }
        return Status.VALID;
    }

    /**
     * Resolves {@code mirror}'s bound master hatch safely (checks {@code world.isBlockLoaded} before
     * touching the master's tile entity so unloaded chunks are never force-loaded).
     */
    public static Resolution resolve(Object mirror) {
        if (mirror == null) {
            return new Resolution(Status.UNBOUND, null, null, 0);
        }
        boolean isMasterInit = readBooleanField(mirror, "isMasterInit");
        int mx = readIntField(mirror, "masterX");
        int my = readIntField(mirror, "masterY");
        int mz = readIntField(mirror, "masterZ");
        BlockPos pos = isMasterInit ? new BlockPos(mx, my, mz) : null;

        World world = readWorld(mirror);
        int dim = world != null && world.provider != null ? world.provider.getDimension() : 0;

        if (!isMasterInit) {
            return new Resolution(Status.UNBOUND, null, null, dim);
        }
        if (world == null || !world.isBlockLoaded(pos)) {
            return new Resolution(Status.CHUNK_UNLOADED, null, pos, dim);
        }

        Object master = invokeGetMaster(mirror);
        if (master == null) {
            master = invokeTrySetMaster(mirror, mx, my, mz);
        }
        boolean valid = master != null && PatternSlotInspector.isControllerValid(master);
        Status status = classify(true, true, master, valid);
        return new Resolution(status, status == Status.VALID ? master : null, pos, dim);
    }

    /** Builds the red localized error chat message for a non-valid mirror resolution. */
    public static ITextComponent buildErrorMessage(Status status) {
        String key = switch (status) {
            case UNBOUND -> LANG_UNBOUND;
            case CHUNK_UNLOADED -> LANG_UNLOADED;
            case MASTER_MISSING, VALID -> LANG_MISSING;
        };
        TextComponentTranslation msg = new TextComponentTranslation(key);
        msg.getStyle().setColor(TextFormatting.RED);
        return msg;
    }

    /** Safely reads an {@link IItemHandler} field (e.g. {@code patternInventory}) from a hatch. */
    public static IItemHandler readInventoryField(Object hatch, String fieldName) {
        if (hatch == null) {
            return null;
        }
        for (Class<?> type = hatch.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(fieldName);
                field.setAccessible(true);
                Object value = field.get(hatch);
                return value instanceof IItemHandler handler ? handler : null;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep walking up superclasses.
            }
        }
        return null;
    }

    public static boolean isMasterOnline(Object mirror) {
        Resolution res = resolve(mirror);
        if (!res.isValid()) {
            return false;
        }
        try {
            Object val = res.master().getClass().getMethod("isOnline").invoke(res.master());
            if (val instanceof Boolean online) {
                return online;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Fall through to field lookup.
        }
        return readBooleanField(res.master(), "isOnline");
    }

    public static boolean isMasterWorkingEnabled(Object mirror) {
        Resolution res = resolve(mirror);
        if (!res.isValid()) {
            return false;
        }
        try {
            Object val = res.master().getClass().getMethod("isWorkingEnabled").invoke(res.master());
            return val instanceof Boolean enabled && enabled;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return false;
        }
    }

    public static String masterTranslationKey(Object mirror, String fallback) {
        Resolution res = resolve(mirror);
        if (!res.isValid()) {
            return fallback;
        }
        try {
            Object val = res.master().getClass().getMethod("getMetaFullName").invoke(res.master());
            if (val instanceof String key && !key.isEmpty()) {
                return key;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // Use fallback.
        }
        return fallback;
    }

    private static World readWorld(Object part) {
        try {
            Object value = part.getClass().getMethod("getWorld").invoke(part);
            return value instanceof World world ? world : null;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Object invokeGetMaster(Object mirror) {
        try {
            return mirror.getClass().getMethod("getMaster").invoke(mirror);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static Object invokeTrySetMaster(Object mirror, int x, int y, int z) {
        try {
            return mirror.getClass().getMethod("trySetMasterFromCoord", int.class, int.class, int.class)
                .invoke(mirror, x, y, z);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.getBoolean(target);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep walking up.
            }
        }
        return false;
    }

    private static int readIntField(Object target, String name) {
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.getInt(target);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // Keep walking up.
            }
        }
        return 0;
    }
}
