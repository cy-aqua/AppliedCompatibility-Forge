package github.formlessdragon.appcompat.bridge.serverguard;

import net.minecraft.advancements.DisplayInfo;
import net.minecraft.command.ICommandSender;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.MobSpawnerBaseLogic;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldInfo;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;

/**
 * Dual-side runtime helpers invoked by {@code ServerSideSafetyTransformer} and postApply mixin
 * patches to prevent dedicated-server crashes and SP/LAN vs. dedicated-server inconsistencies
 * across third-party mods (item:152).
 * <p>
 * Keeps zero hard class links to optional mods or {@code @SideOnly(Side.CLIENT)} classes.
 */
public final class ServerSideSafetyRuntime {

    private static final String CLIENT_I18N_CLASS = "net.minecraft.client.resources.I18n";
    private static final String CLIENT_GUI_SCREEN_CLASS = "net.minecraft.client.gui.GuiScreen";
    private static final String GT_TOOLTIP_HELPER_CLASS = "gregtech.client.utils.TooltipHelper";
    private static final String GT_PATTERN_ERROR_CLASS = "gregtech.api.pattern.PatternError";
    private static final String GT_PATTERN_STRING_ERROR_CLASS = "gregtech.api.pattern.PatternStringError";

    private static volatile boolean clientI18nResolved;
    private static volatile Method clientI18nFormatMethod;
    private static volatile Method clientI18nHasKeyMethod;

    private static volatile boolean clientClipboardResolved;
    private static volatile Method clientClipboardMethod;

    private static volatile boolean gtCtrlDownResolved;
    private static volatile Method gtCtrlDownMethod;

    private static volatile boolean displayInfoFieldsResolved;
    private static volatile Field displayInfoIconField;
    private static volatile Field displayInfoXField;
    private static volatile Field displayInfoYField;

    private ServerSideSafetyRuntime() {
    }

    // -------------------------------------------------------------------------
    // Side-safe localization (EnderUtilities, BetterQuesting, GregTech)
    // -------------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    public static String translate(@Nullable final String key, @Nullable final Object... args) {
        if (key == null) {
            return "";
        }
        final Object[] safeArgs = args == null ? new Object[0] : args;
        if (ServerSideSafetyGate.isPhysicalClient()) {
            final Method formatMethod = resolveClientI18nFormat();
            if (formatMethod != null) {
                try {
                    final Object formatted = formatMethod.invoke(null, key, safeArgs);
                    if (formatted instanceof String s) {
                        return s;
                    }
                } catch (final Throwable ignored) {
                    // Fall back to dual-side LanguageMap if client Locale is not initialized.
                }
            }
        }
        if (safeArgs.length == 0) {
            return net.minecraft.util.text.translation.I18n.translateToLocal(key);
        }
        return net.minecraft.util.text.translation.I18n.translateToLocalFormatted(key, safeArgs);
    }

    @SuppressWarnings("deprecation")
    public static boolean hasTranslationKey(@Nullable final String key) {
        if (key == null) {
            return false;
        }
        if (ServerSideSafetyGate.isPhysicalClient()) {
            final Method hasKeyMethod = resolveClientI18nHasKey();
            if (hasKeyMethod != null) {
                try {
                    final Object result = hasKeyMethod.invoke(null, key);
                    if (result instanceof Boolean b) {
                        return b;
                    }
                } catch (final Throwable ignored) {
                    // Fall back to dual-side LanguageMap.
                }
            }
        }
        return net.minecraft.util.text.translation.I18n.canTranslate(key);
    }

    // -------------------------------------------------------------------------
    // GregTech #2901: MultiblockBuilderBehavior PatternError & MetaTileEntity getPickItem
    // -------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public static String formatGregTechPatternError(@Nullable final Object patternError) {
        if (patternError == null) {
            return "";
        }
        final Class<?> errorClass = patternError.getClass();
        final String className = errorClass.getName();

        // PatternStringError (and any subclass declaring translateKey).
        final String translateKey = tryReadStringField(patternError, "translateKey");
        if (translateKey != null) {
            return translate(translateKey);
        }

        // Preserve any custom third-party PatternError subclass override on physical client.
        if (ServerSideSafetyGate.isPhysicalClient()
            && !GT_PATTERN_ERROR_CLASS.equals(className)
            && !GT_PATTERN_STRING_ERROR_CLASS.equals(className)) {
            try {
                final Method custom = errorClass.getMethod("getErrorInfo");
                if (!GT_PATTERN_ERROR_CLASS.equals(custom.getDeclaringClass().getName())) {
                    final Object info = custom.invoke(patternError);
                    if (info instanceof String s) {
                        return s;
                    }
                }
            } catch (final Throwable ignored) {
                // Fall through to dual-side candidate formatting.
            }
        }

        // Standard dual-side PatternError formatting (mirrors PatternError#getErrorInfo).
        final StringBuilder builder = new StringBuilder();
        try {
            final Method getCandidates = errorClass.getMethod("getCandidates");
            final Object rawCandidates = getCandidates.invoke(patternError);
            if (rawCandidates instanceof List<?> candidates) {
                for (int i = 0; i < candidates.size(); i++) {
                    final Object entry = candidates.get(i);
                    if (entry instanceof List<?> group && !group.isEmpty()) {
                        final Object first = group.get(0);
                        if (first instanceof ItemStack stack && !stack.isEmpty()) {
                            builder.append(stack.getDisplayName());
                            builder.append(", ");
                        }
                    }
                }
            }
        } catch (final Throwable ignored) {
            // Keep partial/empty candidate list rather than crashing server.
        }
        builder.append("...");

        Object pos = null;
        try {
            final Method getPos = errorClass.getMethod("getPos");
            pos = getPos.invoke(patternError);
        } catch (final Throwable ignored) {
            pos = null;
        }
        return translate("gregtech.multiblock.pattern.error", builder.toString(), pos != null ? pos : "");
    }

    public static boolean isGregTechCtrlDownSafe() {
        if (!ServerSideSafetyGate.isPhysicalClient() || !ServerSideSafetyGate.isEffectiveClient()) {
            return false;
        }
        final Method method = resolveGtCtrlDown();
        if (method == null) {
            return false;
        }
        try {
            final Object result = method.invoke(null);
            return result instanceof Boolean b && b;
        } catch (final Throwable ignored) {
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // supermartijn642corelib: EntityMixin#move -> Entity#setVelocity
    // -------------------------------------------------------------------------

    public static void setEntityVelocity(@Nullable final Entity entity,
                                         final double x,
                                         final double y,
                                         final double z) {
        if (entity == null) {
            return;
        }
        entity.motionX = x;
        entity.motionY = y;
        entity.motionZ = z;
    }

    // -------------------------------------------------------------------------
    // UniversalTweaks: UTTimeCommandMixin / UTJEDTimeCommandMixin -> World#setTotalWorldTime
    // -------------------------------------------------------------------------

    public static void setWorldTotalTime(@Nullable final World world, final long totalTime) {
        if (world == null) {
            return;
        }
        final WorldInfo info = world.getWorldInfo();
        if (info != null) {
            info.setWorldTotalTime(totalTime);
        }
    }

    // -------------------------------------------------------------------------
    // BetterQuesting: AdvancementDump DisplayInfo fields & BQ_CommandDebug guard
    // -------------------------------------------------------------------------

    public static ItemStack getDisplayInfoIcon(@Nullable final DisplayInfo displayInfo) {
        if (displayInfo == null) {
            return ItemStack.EMPTY;
        }
        resolveDisplayInfoFields();
        final Field field = displayInfoIconField;
        if (field != null) {
            try {
                final Object value = field.get(displayInfo);
                if (value instanceof ItemStack stack) {
                    return stack;
                }
            } catch (final Throwable ignored) {
                return ItemStack.EMPTY;
            }
        }
        return ItemStack.EMPTY;
    }

    public static float getDisplayInfoX(@Nullable final DisplayInfo displayInfo) {
        if (displayInfo == null) {
            return 0.0F;
        }
        resolveDisplayInfoFields();
        final Field field = displayInfoXField;
        if (field != null) {
            try {
                return field.getFloat(displayInfo);
            } catch (final Throwable ignored) {
                return 0.0F;
            }
        }
        return 0.0F;
    }

    public static float getDisplayInfoY(@Nullable final DisplayInfo displayInfo) {
        if (displayInfo == null) {
            return 0.0F;
        }
        resolveDisplayInfoFields();
        final Field field = displayInfoYField;
        if (field != null) {
            try {
                return field.getFloat(displayInfo);
            } catch (final Throwable ignored) {
                return 0.0F;
            }
        }
        return 0.0F;
    }

    public static boolean guardDedicatedServerDebugCommand(@Nullable final ICommandSender sender) {
        if (ServerSideSafetyGate.isPhysicalClient()) {
            return false;
        }
        if (sender != null) {
            sender.sendMessage(new TextComponentString(
                "bq_debug is a client-only development command and cannot run on a dedicated server."
            ));
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // ModularUI: TileEntityGuiFactory#verifyTile & SClipboard#copyToClipboard
    // -------------------------------------------------------------------------

    public static void verifyModularUiTile(@Nullable final EntityPlayer player,
                                           @Nullable final TileEntity tile) {
        Objects.requireNonNull(player);
        Objects.requireNonNull(tile);
        if (tile.isInvalid()) {
            throw new IllegalArgumentException("Can't open invalid TileEntity GUI!");
        }
        if (player.world != tile.getWorld()) {
            throw new IllegalArgumentException("TileEntity must be in same dimension as the player!");
        }
    }

    public static boolean isServerSideClipboardTarget(@Nullable final EntityPlayer player) {
        return player instanceof EntityPlayerMP;
    }

    public static void setClientClipboardSafe(@Nullable final String text) {
        if (text == null || !ServerSideSafetyGate.isPhysicalClient()) {
            return;
        }
        final Method method = resolveClientClipboardMethod();
        if (method != null) {
            try {
                method.invoke(null, text);
            } catch (final Throwable ignored) {
                // Ignore headless/uninitialized client GUI clipboard errors.
            }
        }
    }

    // -------------------------------------------------------------------------
    // GTLiteCore & TheOneProbe: TOP server-side provider fixes
    // -------------------------------------------------------------------------

    public static String formatTopLocalizedKey(@Nullable final String key, @Nullable final Object... args) {
        if (key == null || key.isEmpty()) {
            return "";
        }
        if (args == null || args.length == 0) {
            return "{*" + key + "*}";
        }
        return translate(key, args);
    }

    public static String resolveMobSpawnerEntityName(@Nullable final MobSpawnerBaseLogic logic) {
        if (logic == null) {
            return "Unknown";
        }
        final NBTTagCompound tag = new NBTTagCompound();
        logic.writeToNBT(tag);
        return resolveMobSpawnerEntityNameFromNbt(tag);
    }

    public static String resolveMobSpawnerEntityNameFromNbt(@Nullable final NBTTagCompound spawnerTag) {
        if (spawnerTag == null) {
            return "Unknown";
        }
        String entityId = "";
        if (spawnerTag.hasKey("SpawnData", 10)) {
            final NBTTagCompound spawnData = spawnerTag.getCompoundTag("SpawnData");
            if (spawnData.hasKey("CustomName", 8)) {
                final String customName = spawnData.getString("CustomName");
                if (!customName.isEmpty()) {
                    return customName;
                }
            }
            entityId = spawnData.getString("id");
        }
        if (entityId.isEmpty() && spawnerTag.hasKey("EntityId", 8)) {
            entityId = spawnerTag.getString("EntityId");
        }
        if (entityId.isEmpty()) {
            return "Unknown";
        }
        final String translationName = EntityList.getTranslationName(new ResourceLocation(entityId));
        if (translationName != null && !translationName.isEmpty()) {
            return "{*entity." + translationName + ".name*}";
        }
        return entityId;
    }

    // -------------------------------------------------------------------------
    // ae2gtaddon: MixinConfigPlugin dedicated-server guard for MixinEncodingModePanel
    // -------------------------------------------------------------------------

    public static boolean shouldBlockAe2GtAddonMixin(@Nullable final String targetClassName,
                                                     @Nullable final String mixinClassName) {
        if (ServerSideSafetyGate.isPhysicalClient()) {
            return false;
        }
        if (mixinClassName != null
            && (mixinClassName.endsWith(".MixinEncodingModePanel")
                || mixinClassName.endsWith(".MixinProcessingEncodingPanel"))) {
            return true;
        }
        if (targetClassName != null
            && (targetClassName.startsWith("ae2.client.")
                || targetClassName.startsWith("net.minecraft.client."))) {
            return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Cached reflection helpers (loaded lazily, strictly side-gated)
    // -------------------------------------------------------------------------

    @Nullable
    private static Method resolveClientI18nFormat() {
        resolveClientI18n();
        return clientI18nFormatMethod;
    }

    @Nullable
    private static Method resolveClientI18nHasKey() {
        resolveClientI18n();
        return clientI18nHasKeyMethod;
    }

    private static void resolveClientI18n() {
        if (clientI18nResolved) {
            return;
        }
        clientI18nResolved = true;
        try {
            final Class<?> i18nClass = Class.forName(CLIENT_I18N_CLASS);
            clientI18nFormatMethod = findStaticMethod(
                i18nClass,
                new String[] { "func_135052_a", "format" },
                String.class,
                Object[].class
            );
            clientI18nHasKeyMethod = findStaticMethod(
                i18nClass,
                new String[] { "func_188566_a", "hasKey" },
                String.class
            );
        } catch (final Throwable ignored) {
            clientI18nFormatMethod = null;
            clientI18nHasKeyMethod = null;
        }
    }

    @Nullable
    private static Method resolveClientClipboardMethod() {
        if (clientClipboardResolved) {
            return clientClipboardMethod;
        }
        clientClipboardResolved = true;
        try {
            final Class<?> guiScreenClass = Class.forName(CLIENT_GUI_SCREEN_CLASS);
            clientClipboardMethod = findStaticMethod(
                guiScreenClass,
                new String[] { "func_146275_d", "setClipboardString" },
                String.class
            );
        } catch (final Throwable ignored) {
            clientClipboardMethod = null;
        }
        return clientClipboardMethod;
    }

    @Nullable
    private static Method resolveGtCtrlDown() {
        if (gtCtrlDownResolved) {
            return gtCtrlDownMethod;
        }
        gtCtrlDownResolved = true;
        try {
            final Class<?> helperClass = Class.forName(GT_TOOLTIP_HELPER_CLASS);
            gtCtrlDownMethod = findStaticMethod(helperClass, new String[] { "isCtrlDown" });
        } catch (final Throwable ignored) {
            gtCtrlDownMethod = null;
        }
        return gtCtrlDownMethod;
    }

    private static void resolveDisplayInfoFields() {
        if (displayInfoFieldsResolved) {
            return;
        }
        displayInfoFieldsResolved = true;
        displayInfoIconField = findDeclaredField(DisplayInfo.class, "field_192301_b", "icon");
        displayInfoXField = findDeclaredField(DisplayInfo.class, "field_192304_e", "x");
        displayInfoYField = findDeclaredField(DisplayInfo.class, "field_192305_f", "y");
    }

    @Nullable
    private static Method findStaticMethod(final Class<?> owner,
                                           final String[] names,
                                           final Class<?>... parameterTypes) {
        for (int i = 0; i < names.length; i++) {
            try {
                final Method method = owner.getDeclaredMethod(names[i], parameterTypes);
                method.setAccessible(true);
                return method;
            } catch (final NoSuchMethodException ignored) {
                // Try next SRG/MCP alias.
            }
        }
        return null;
    }

    @Nullable
    private static Field findDeclaredField(final Class<?> owner, final String... names) {
        for (int i = 0; i < names.length; i++) {
            try {
                final Field field = owner.getDeclaredField(names[i]);
                field.setAccessible(true);
                return field;
            } catch (final NoSuchFieldException ignored) {
                // Try next SRG/MCP alias.
            }
        }
        return null;
    }

    @Nullable
    private static String tryReadStringField(final Object instance, final String fieldName) {
        Class<?> current = instance.getClass();
        while (current != null && current != Object.class) {
            try {
                final Field field = current.getDeclaredField(fieldName);
                if (field.getType() == String.class) {
                    field.setAccessible(true);
                    final Object value = field.get(instance);
                    if (value instanceof String s) {
                        return s;
                    }
                }
                return null;
            } catch (final NoSuchFieldException ignored) {
                current = current.getSuperclass();
            } catch (final Throwable ignored) {
                return null;
            }
        }
        return null;
    }
}
