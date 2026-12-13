package github.formlessdragon.appcompat.bridge.gtceu;

import appeng.core.sync.network.NetworkHandler;
import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandlers;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.SlotGroupWidget;
import com.cleanroommc.modularui.widgets.layout.Grid;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.mui.GTGuiTextures;
import gregtech.api.mui.GTGuis;
import gregtechlite.gtlitecore.api.gui.GTLiteMuiTextures;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextFormatting;

import java.util.ArrayList;
import java.util.List;

/**
 * Builds the 199x208 read-only MUI2 interface for {@code PartMachineMECraftingPatternInputMirror}.
 * <p>
 * Security &amp; UI invariants:
 * <ul>
 *     <li>All 36 pattern slots, 9 manual slots, and the circuit slot bind {@link ReadOnlyItemHandlerView}
 *     with {@code ModularSlot.accessibility(false, false)} and NO {@code slotGroup} shift-click target,
 *     so packet spoofing or shift-clicking cannot duplicate items or alter circuits.</li>
 *     <li>Those read-only slots and the working-state indicator draw the GT research-station style
 *     {@code 0x80404040} overlay mask ({@link PatternHatchGuiTextures#READONLY_SLOT_MASK}).</li>
 *     <li>NO refund button and NO refund SyncHandler are registered.</li>
 *     <li>Right column y=70 hosts the Locate Master button (no mask) sending
 *     {@link appeng.core.sync.packets.PacketHighlightPatternMaster} for 9 seconds; y=92 hosts the
 *     read-only Buffered Materials popup toggle button (no mask).</li>
 * </ul>
 */
public final class PatternMirrorUiBuilder {

    public static final int PANEL_WIDTH = 199;
    public static final int PANEL_HEIGHT = 208;
    public static final int PATTERN_ROWS = 4;
    public static final int PATTERN_COLS = 9;
    public static final int PATTERN_SLOTS = PATTERN_ROWS * PATTERN_COLS; // 36
    public static final int MANUAL_SLOTS = 9;

    public static final int RIGHT_COLUMN_X = 176;
    public static final int WORKING_INDICATOR_Y = 26;
    public static final int CIRCUIT_SLOT_Y = 48;
    public static final int LOCATE_BUTTON_Y = 70;
    public static final int BUFFERED_BUTTON_Y = 92;

    private PatternMirrorUiBuilder() {
    }

    public static ModularPanel build(MetaTileEntity mirror, PosGuiData guiData,
                                     PanelSyncManager syncManager, UISettings settings) {
        MirrorMasterResolver.Resolution initial = MirrorMasterResolver.resolve(mirror);
        Object master = initial.master();

        ReadOnlyItemHandlerView patternView = ReadOnlyItemHandlerView.ofOrFixedEmpty(
            MirrorMasterResolver.readInventoryField(master, "patternInventory"), PATTERN_SLOTS);
        ReadOnlyItemHandlerView manualView = ReadOnlyItemHandlerView.ofOrFixedEmpty(
            MirrorMasterResolver.readInventoryField(master, "manualInventory"), MANUAL_SLOTS);
        ReadOnlyItemHandlerView circuitView = ReadOnlyItemHandlerView.ofOrFixedEmpty(
            MirrorMasterResolver.readInventoryField(master, "circuitInventory"), 1);

        BooleanSyncValue onlineSync = new BooleanSyncValue(
            () -> MirrorMasterResolver.isMasterOnline(mirror),
            ignored -> {
            }
        );
        syncManager.syncValue("appcompat_mirror_online", 0, onlineSync);

        BooleanSyncValue workingSync = new BooleanSyncValue(
            () -> MirrorMasterResolver.isMasterWorkingEnabled(mirror),
            ignored -> {
            }
        );
        syncManager.syncValue("appcompat_mirror_working", 0, workingSync);

        ModularPanel panel = GTGuis.createPanel(mirror, PANEL_WIDTH, PANEL_HEIGHT);

        String titleKey = MirrorMasterResolver.masterTranslationKey(mirror, mirror.getMetaFullName());
        panel.child(IKey.comp(
                IKey.lang(titleKey),
                IKey.lang("appcompat.pattern_hatch.mirror.title_suffix"))
            .asWidget()
            .pos(5, 5));

        panel.child(PatternHatchGuiTextures.READONLY_BADGE.asWidget()
            .pos(180, 4)
            .size(12, 12)
            .tooltip(t -> t.addLine(IKey.lang("appcompat.pattern_hatch.mirror.readonly_tooltip")
                .style(TextFormatting.GRAY))));

        panel.child(IKey.lang(() -> onlineSync.getBoolValue()
                ? "gregtech.gui.me_network.online"
                : "gregtech.gui.me_network.offline")
            .asWidget()
            .pos(5, 16));

        // Player inventory (no machine slot groups registered -> shift-click cannot insert into mirror)
        panel.child(SlotGroupWidget.playerInventory(false).left(7).bottom(7));

        // 36 read-only pattern slots (4x9) with 0x80404040 mask
        List<List<IWidget>> patternMatrix = new ArrayList<>(PATTERN_ROWS);
        for (int row = 0; row < PATTERN_ROWS; row++) {
            List<IWidget> rowWidgets = new ArrayList<>(PATTERN_COLS);
            for (int col = 0; col < PATTERN_COLS; col++) {
                int idx = row * PATTERN_COLS + col;
                ItemSlot slot = new ItemSlot()
                    .background(new IDrawable[] { GTGuiTextures.SLOT, GTLiteMuiTextures.PATTERN_OVERLAY })
                    .overlay(PatternHatchGuiTextures.READONLY_SLOT_MASK)
                    .slot(SyncHandlers.itemSlot(patternView, idx).accessibility(false, false));
                rowWidgets.add(slot);
            }
            patternMatrix.add(rowWidgets);
        }
        panel.child(new Grid()
            .left(8)
            .top(26)
            .height(PATTERN_ROWS * 18)
            .minElementMargin(0, 0)
            .minColWidth(18)
            .minRowHeight(18)
            .matrix(patternMatrix));

        // 9 read-only manual slots (1x9) with 0x80404040 mask
        List<IWidget> manualRow = new ArrayList<>(MANUAL_SLOTS);
        for (int col = 0; col < MANUAL_SLOTS; col++) {
            ItemSlot slot = new ItemSlot()
                .background(GTGuiTextures.SLOT)
                .overlay(PatternHatchGuiTextures.READONLY_SLOT_MASK)
                .slot(SyncHandlers.itemSlot(manualView, col).accessibility(false, false));
            manualRow.add(slot);
        }
        List<List<IWidget>> manualMatrix = new ArrayList<>(1);
        manualMatrix.add(manualRow);
        panel.child(new Grid()
            .left(8)
            .top(26 + PATTERN_ROWS * 18 + 4)
            .height(18)
            .minElementMargin(0, 0)
            .minColWidth(18)
            .minRowHeight(18)
            .matrix(manualMatrix));

        // Right column y=26: read-only working-enabled power status indicator with 0x80404040 mask
        panel.child(new Widget<>()
            .pos(RIGHT_COLUMN_X, WORKING_INDICATOR_Y)
            .size(18, 18)
            .background(new DynamicDrawable(() -> workingSync.getBoolValue()
                ? GTGuiTextures.SLOT
                : GTGuiTextures.BUTTON))
            .overlay(new IDrawable[] {
                new DynamicDrawable(() -> workingSync.getBoolValue()
                    ? GTGuiTextures.BUTTON_POWER[1]
                    : GTGuiTextures.BUTTON_POWER[0]),
                PatternHatchGuiTextures.READONLY_SLOT_MASK
            })
            .tooltipAutoUpdate(true)
            .tooltipBuilder(tooltip -> {
                tooltip.addLine(IKey.lang(workingSync.getBoolValue()
                    ? PatternHatchUiBuilder.LANG_WORKING_ENABLED
                    : PatternHatchUiBuilder.LANG_WORKING_DISABLED));
                tooltip.addLine(IKey.lang("appcompat.pattern_hatch.mirror.readonly_tooltip")
                    .style(TextFormatting.GRAY));
            }));

        // Right column y=48: read-only circuit slot with 0x80404040 mask (no mutation handler)
        panel.child(new ItemSlot()
            .pos(RIGHT_COLUMN_X, CIRCUIT_SLOT_Y)
            .size(18, 18)
            .background(new IDrawable[] { GTGuiTextures.SLOT, GTGuiTextures.INT_CIRCUIT_OVERLAY })
            .overlay(PatternHatchGuiTextures.READONLY_SLOT_MASK)
            .slot(SyncHandlers.itemSlot(circuitView, 0).accessibility(false, false)));

        // Right column y=70: Locate Master button (NO mask, NO refund button on mirror!)
        InteractionSyncHandler locateSync = new InteractionSyncHandler()
            .setOnMousePressed(mouseData -> {
                if (mouseData.mouseButton != 0) {
                    return;
                }
                handleLocateMaster(mirror, syncManager.getPlayer());
            });
        syncManager.syncValue("appcompat_locate_master_btn", 0, locateSync);

        panel.child(new ButtonWidget<>()
            .pos(RIGHT_COLUMN_X, LOCATE_BUTTON_Y)
            .size(18, 18)
            .background(GTGuiTextures.BUTTON)
            .overlay(PatternHatchGuiTextures.BTN_LOCATE_OVERLAY)
            .syncHandler(locateSync)
            .tooltip(tooltip -> tooltip
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.locate.title"))
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.locate.desc").style(TextFormatting.GRAY))));

        // Right column y=92: Read-only Buffered Materials popup button (NO mask)
        IPanelHandler bufferedPanel = syncManager.syncedPanel(
            BufferedMaterialsPanel.PANEL_KEY,
            true,
            (subSyncManager, panelHandler) -> BufferedMaterialsPanel.build(
                panel,
                subSyncManager,
                panelHandler,
                () -> MirrorMasterResolver.resolve(mirror).master(),
                true,
                null
            )
        );

        panel.child(new ButtonWidget<>()
            .pos(RIGHT_COLUMN_X, BUFFERED_BUTTON_Y)
            .size(18, 18)
            .background(GTGuiTextures.BUTTON)
            .overlay(new DynamicDrawable(() -> bufferedPanel.isPanelOpen()
                ? PatternHatchGuiTextures.BTN_BUFFERED_ACTIVE
                : PatternHatchGuiTextures.BTN_BUFFERED_IDLE))
            .onMousePressed(mouseButton -> {
                if (mouseButton == 0) {
                    bufferedPanel.togglePanel();
                    return true;
                }
                return false;
            })
            .tooltip(tooltip -> tooltip
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.buffered.title"))
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.buffered.desc").style(TextFormatting.GRAY))));

        return panel;
    }

    /** Server-side locate handler: validates bound master and sends 9s highlight packet. */
    public static void handleLocateMaster(Object mirror, EntityPlayer player) {
        if (player == null || (player.getEntityWorld() != null && player.getEntityWorld().isRemote)) {
            return;
        }
        MirrorMasterResolver.Resolution res = MirrorMasterResolver.resolve(mirror);
        if (!res.isValid() || res.masterPos() == null) {
            player.sendMessage(MirrorMasterResolver.buildErrorMessage(res.status()));
            return;
        }
        if (player instanceof EntityPlayerMP mp) {
            BlockPos pos = res.masterPos();
            NetworkHandler.instance().sendHighlightPatternMaster(
                mp,
                res.dimensionId(),
                pos.getX(),
                pos.getY(),
                pos.getZ(),
                PatternMasterHighlightClientBridge.DEFAULT_DURATION_MS
            );
        }
    }
}
