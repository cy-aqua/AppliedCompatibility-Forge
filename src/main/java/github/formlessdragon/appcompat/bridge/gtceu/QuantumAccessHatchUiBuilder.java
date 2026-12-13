package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.api.config.AccessRestriction;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.CycleButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import gregtech.api.mui.GTGuiTextures;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.text.TextFormatting;

/**
 * Enhances {@code PartMachineQuantumAccessHatch}'s MUI2 panel with:
 * <ul>
 *     <li>4-state {@link AccessRestriction} selector (Read/Write, Read Only, Write Only, No Access)</li>
 *     <li>Sticky mode toggle (matching AE2 Storage Bus sticky semantics)</li>
 *     <li>Live ME online + controller array type + working/paused status indicator</li>
 * </ul>
 * Preserves the original title (5, 5) and priority input row (5, 22).
 */
public final class QuantumAccessHatchUiBuilder {

    public static final int PANEL_WIDTH = 176;
    public static final int PANEL_HEIGHT = 104;

    private static final int LABEL_X = 5;
    private static final int CONTROL_X = 72;
    private static final int CONTROL_WIDTH = 98;
    private static final int CONTROL_HEIGHT = 18;

    private static final int ACCESS_ROW_Y = 44;
    private static final int STICKY_ROW_Y = 66;
    private static final int STATUS_ROW_Y = 89;

    public static final int STATUS_ONLINE_BIT = 1;
    public static final int STATUS_WORKING_BIT = 2;
    public static final int STATUS_KIND_SHIFT = 2;

    private QuantumAccessHatchUiBuilder() {
    }

    /**
     * Guards {@code PartMachineQuantumAccessHatch.readFromNBT} against out-of-range {@code readMode}
     * ordinals before the array lookup executes.
     */
    public static void sanitizeReadModeTag(final NBTTagCompound data) {
        if (data != null && data.hasKey("readMode")) {
            final int raw = data.getInteger("readMode");
            if (raw < 0 || raw >= AccessRestriction.values().length) {
                data.setInteger("readMode", AccessRestriction.READ_WRITE.ordinal());
            }
        }
    }

    /**
     * Ensures missing {@code readMode} NBT tags fall back to {@link AccessRestriction#READ_WRITE}
     * instead of GTLiteCore's ordinal-0 {@link AccessRestriction#NO_ACCESS}.
     */
    public static AccessRestriction resolveReadModeAfterLoad(final NBTTagCompound data,
                                                             final AccessRestriction loaded) {
        if (data != null && !data.hasKey("readMode")) {
            return AccessRestriction.READ_WRITE;
        }
        return loaded == null ? AccessRestriction.READ_WRITE : loaded;
    }

    public static int packStatus(final boolean online, final int controllerKind, final boolean workingEnabled) {
        int bits = 0;
        if (online) {
            bits |= STATUS_ONLINE_BIT;
        }
        if (workingEnabled) {
            bits |= STATUS_WORKING_BIT;
        }
        bits |= (controllerKind & 0x3) << STATUS_KIND_SHIFT;
        return bits;
    }

    public static String statusLangKey(final int packedStatus) {
        final boolean online = (packedStatus & STATUS_ONLINE_BIT) != 0;
        final boolean working = (packedStatus & STATUS_WORKING_BIT) != 0;
        final int kind = (packedStatus >>> STATUS_KIND_SHIFT) & 0x3;
        if (kind == QuantumAccessHatchBridge.CONTROLLER_NONE) {
            return online
                ? "appcompat.quantum_access_hatch.status.online_unformed"
                : "appcompat.quantum_access_hatch.status.offline_unformed";
        }
        if (!working) {
            return online
                ? "appcompat.quantum_access_hatch.status.online_paused"
                : "appcompat.quantum_access_hatch.status.offline_paused";
        }
        if (kind == QuantumAccessHatchBridge.CONTROLLER_ITEM_ARRAY) {
            return online
                ? "appcompat.quantum_access_hatch.status.online_item"
                : "appcompat.quantum_access_hatch.status.offline_item";
        }
        return online
            ? "appcompat.quantum_access_hatch.status.online_fluid"
            : "appcompat.quantum_access_hatch.status.offline_fluid";
    }

    public static void enhancePanel(final QuantumAccessHatchBridge hatch,
                                    final ModularPanel panel,
                                    final PanelSyncManager syncManager) {
        if (hatch == null || panel == null || syncManager == null) {
            return;
        }

        panel.size(PANEL_WIDTH, PANEL_HEIGHT);

        final IntSyncValue accessSync = new IntSyncValue(
            () -> {
                final AccessRestriction mode = hatch.appcompat$getReadMode();
                return mode == null ? AccessRestriction.READ_WRITE.ordinal() : mode.ordinal();
            },
            hatch::appcompat$setReadModeOrdinal
        );
        syncManager.syncValue("appcompat_quantum_access_mode", 0, accessSync);

        final IntSyncValue stickySync = new IntSyncValue(
            () -> hatch.appcompat$isSticky() ? 1 : 0,
            value -> hatch.appcompat$setSticky(value != 0)
        );
        syncManager.syncValue("appcompat_quantum_sticky", 0, stickySync);

        final IntSyncValue statusSync = new IntSyncValue(
            () -> packStatus(
                hatch.appcompat$isMeOnline(),
                hatch.appcompat$getControllerKind(),
                hatch.appcompat$isControllerWorkingEnabled()
            )
        );
        syncManager.syncValue("appcompat_quantum_status", 0, statusSync);

        // Row 2 (y=44): Access Restriction 4-state cycle button
        panel.child(new TextWidget<>(IKey.lang("appcompat.quantum_access_hatch.access.label"))
            .pos(LABEL_X, ACCESS_ROW_Y + 5)
            .width(64));

        panel.child(new CycleButtonWidget()
            .pos(CONTROL_X, ACCESS_ROW_Y)
            .size(CONTROL_WIDTH, CONTROL_HEIGHT)
            .stateCount(4)
            .value(accessSync)
            .background(GTGuiTextures.BUTTON)
            .stateOverlay(AccessRestriction.NO_ACCESS.ordinal(),
                IKey.lang("appcompat.quantum_access_hatch.access.no_access").style(TextFormatting.RED))
            .stateOverlay(AccessRestriction.READ.ordinal(),
                IKey.lang("appcompat.quantum_access_hatch.access.read").style(TextFormatting.AQUA))
            .stateOverlay(AccessRestriction.WRITE.ordinal(),
                IKey.lang("appcompat.quantum_access_hatch.access.write").style(TextFormatting.GOLD))
            .stateOverlay(AccessRestriction.READ_WRITE.ordinal(),
                IKey.lang("appcompat.quantum_access_hatch.access.read_write").style(TextFormatting.GREEN))
            .tooltip(AccessRestriction.NO_ACCESS.ordinal(), tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.no_access.desc").style(TextFormatting.GRAY)))
            .tooltip(AccessRestriction.READ.ordinal(), tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.read.desc").style(TextFormatting.GRAY)))
            .tooltip(AccessRestriction.WRITE.ordinal(), tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.write.desc").style(TextFormatting.GRAY)))
            .tooltip(AccessRestriction.READ_WRITE.ordinal(), tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.access.read_write.desc").style(TextFormatting.GRAY))));

        // Row 3 (y=66): Sticky Mode toggle button
        panel.child(new TextWidget<>(IKey.lang("appcompat.quantum_access_hatch.sticky.label"))
            .pos(LABEL_X, STICKY_ROW_Y + 5)
            .width(64));

        panel.child(new CycleButtonWidget()
            .pos(CONTROL_X, STICKY_ROW_Y)
            .size(CONTROL_WIDTH, CONTROL_HEIGHT)
            .stateCount(2)
            .value(stickySync)
            .background(GTGuiTextures.BUTTON)
            .stateOverlay(0, IKey.lang("appcompat.quantum_access_hatch.sticky.off").style(TextFormatting.GRAY))
            .stateOverlay(1, IKey.lang("appcompat.quantum_access_hatch.sticky.on").style(TextFormatting.YELLOW))
            .tooltip(0, tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.sticky.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.sticky.off.desc").style(TextFormatting.GRAY)))
            .tooltip(1, tooltip -> tooltip
                .addLine(IKey.lang("appcompat.quantum_access_hatch.sticky.tooltip.title"))
                .addLine(IKey.lang("appcompat.quantum_access_hatch.sticky.on.desc").style(TextFormatting.GRAY))));

        // Row 4 (y=89): Live status line
        panel.child(new TextWidget<>(IKey.lang(() -> statusLangKey(statusSync.getIntValue())))
            .pos(LABEL_X, STATUS_ROW_Y)
            .width(PANEL_WIDTH - 10));
    }
}
