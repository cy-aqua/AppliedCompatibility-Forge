package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.value.sync.InteractionSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import gregtech.api.mui.GTGuiTextures;
import net.minecraft.util.text.TextFormatting;

import java.util.List;

/**
 * Enhances the master {@code PartMachineMECraftingPatternInputHatch} MUI2 panel (199x208):
 * <ul>
 *     <li>Replaces the existing y=26 {@code workingEnabled} toggle button's visual overlay and tooltip
 *     with GT's power button icon ({@link GTGuiTextures#BUTTON_POWER}) and accurate working-state text,
 *     without altering its underlying {@code BooleanSyncValue} or toggle semantics.</li>
 *     <li>Adds the right-column Refund Materials button (x=176, y=70) and Buffered Materials popup
 *     toggle button (x=176, y=92).</li>
 * </ul>
 */
public final class PatternHatchUiBuilder {

    public static final int RIGHT_COLUMN_X = 176;
    public static final int REFUND_BUTTON_Y = 70;
    public static final int BUFFERED_BUTTON_Y = 92;

    public static final String LANG_WORKING_ENABLED = "appcompat.pattern_hatch.btn.working.enabled";
    public static final String LANG_WORKING_DISABLED = "appcompat.pattern_hatch.btn.working.disabled";

    private PatternHatchUiBuilder() {
    }

    public static void enhanceMainPanel(Object hatch, ModularPanel panel, PanelSyncManager syncManager) {
        if (hatch == null || panel == null || syncManager == null) {
            return;
        }

        configureWorkingPowerButton(findWorkingToggleButton(panel));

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

    /** Locates the existing y=26 working-enabled {@link ToggleButton} inside the hatch panel tree. */
    static ToggleButton findWorkingToggleButton(IWidget root) {
        if (root == null) {
            return null;
        }
        if (root instanceof ToggleButton toggle) {
            return toggle;
        }
        if (!root.hasChildren()) {
            return null;
        }
        List<IWidget> children = root.getChildren();
        if (children == null) {
            return null;
        }
        for (int i = 0; i < children.size(); i++) {
            ToggleButton found = findWorkingToggleButton(children.get(i));
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * Replaces only the visual icon overlay and tooltip of the y=26 {@code workingEnabled} toggle
     * button, preserving its bound {@code BooleanSyncValue} and synchronization behavior intact.
     */
    static void configureWorkingPowerButton(ToggleButton toggle) {
        if (toggle == null) {
            return;
        }
        configureWorkingPowerButton(toggle, GTGuiTextures.BUTTON_POWER[0], GTGuiTextures.BUTTON_POWER[1]);
    }

    static void configureWorkingPowerButton(ToggleButton toggle, IDrawable offOverlay, IDrawable onOverlay) {
        if (toggle == null) {
            return;
        }
        toggle.overlay(IDrawable.NONE);
        toggle.overlay(true, onOverlay);
        toggle.overlay(false, offOverlay);
        // ToggleButton#tooltipBuilder delegates to AbstractCycleButtonWidget#tooltipDynamic, which
        // appends onto the per-state tooltip[] array. Assigning a non-empty widget-level RichTooltip
        // via Widget#tooltip(RichTooltip) takes precedence in AbstractCycleButtonWidget#getTooltip()
        // and completely replaces the legacy item_auto_input tooltip without chaining onto it.
        RichTooltip powerTooltip = new RichTooltip()
            .parent(toggle)
            .setAutoUpdate(true)
            .tooltipBuilder(tooltip -> tooltip.addLine(IKey.lang(
                toggle.isValueSelected()
                    ? LANG_WORKING_ENABLED
                    : LANG_WORKING_DISABLED)));
        toggle.tooltip(powerTooltip);
    }
}
