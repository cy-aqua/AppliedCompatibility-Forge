package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import gregtech.api.mui.GTGuiTextures;
import net.minecraft.util.text.TextFormatting;

/**
 * Enhances the master {@code PartMachineMECraftingPatternInputHatch} MUI2 panel (199x208) with the
 * right-column Refund Materials button (x=176, y=70) and Buffered Materials popup toggle button
 * (x=176, y=92).
 */
public final class PatternHatchUiBuilder {

    public static final int RIGHT_COLUMN_X = 176;
    public static final int REFUND_BUTTON_Y = 70;
    public static final int BUFFERED_BUTTON_Y = 92;

    private PatternHatchUiBuilder() {
    }

    public static void enhanceMainPanel(Object hatch, ModularPanel panel, PanelSyncManager syncManager) {
        if (hatch == null || panel == null || syncManager == null) {
            return;
        }

        final BufferedMaterialSyncHandler[] activeBufferedHandler = new BufferedMaterialSyncHandler[1];

        IPanelHandler bufferedPanel = syncManager.syncedPanel(
            BufferedMaterialsPanel.PANEL_KEY,
            true,
            (subSyncManager, panelHandler) -> BufferedMaterialsPanel.build(
                panel,
                subSyncManager,
                panelHandler,
                () -> hatch,
                false,
                handler -> activeBufferedHandler[0] = handler
            )
        );

        InteractionSyncHandler refundSync = new InteractionSyncHandler()
            .setOnMousePressed(mouseData -> {
                if (mouseData.mouseButton != 0) {
                    return;
                }
                PatternHatchActions.refundAllToMe(hatch, syncManager.getPlayer());
                BufferedMaterialSyncHandler current = activeBufferedHandler[0];
                if (current != null) {
                    current.requestImmediateRefresh();
                }
            });
        syncManager.syncValue("appcompat_refund_btn", 0, refundSync);

        panel.child(new ButtonWidget<>()
            .pos(RIGHT_COLUMN_X, REFUND_BUTTON_Y)
            .size(18, 18)
            .background(GTGuiTextures.BUTTON)
            .overlay(PatternHatchGuiTextures.BTN_REFUND_OVERLAY)
            .syncHandler(refundSync)
            .tooltip(tooltip -> tooltip
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.refund.title"))
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.refund.desc").style(TextFormatting.GRAY))
                .addLine(IKey.lang("appcompat.pattern_hatch.btn.refund.sneak_hint").style(TextFormatting.AQUA))));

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
    }
}
