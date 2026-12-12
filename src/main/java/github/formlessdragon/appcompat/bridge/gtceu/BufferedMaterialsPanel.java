package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Factory for the MUI2 Buffered Materials popup sub-panel anchored 4px to the right of the
 * 199x208 pattern input hatch / mirror main panel.
 */
public final class BufferedMaterialsPanel {

    public static final String PANEL_KEY = "appcompat_buffered_panel";
    public static final String SYNC_KEY = "appcompat_buffered_sync";

    private BufferedMaterialsPanel() {
    }

    /**
     * Builds the synced popup sub-panel and registers its {@link BufferedMaterialSyncHandler} on
     * {@code subSyncManager} so server scanning only runs while the popup is open.
     */
    public static ModularPanel build(ModularPanel mainPanel,
                                     PanelSyncManager subSyncManager,
                                     IPanelHandler panelHandler,
                                     Supplier<Object> hatchSupplier,
                                     boolean readOnly,
                                     Consumer<BufferedMaterialSyncHandler> activeHandlerCallback) {
        BufferedMaterialsLayout initialLayout = BufferedMaterialsLayout.compute(0, 0);
        ModularPanel popup = new NonBlockingSubPanel(PANEL_KEY);
        popup.relative(mainPanel)
            .left(BufferedMaterialsLayout.POPUP_LEFT_OFFSET)
            .top(0)
            .size(BufferedMaterialsLayout.PANEL_WIDTH, initialLayout.panelHeight());

        BufferedMaterialSyncHandler syncHandler = new BufferedMaterialSyncHandler(hatchSupplier);
        syncHandler.subscribe();
        subSyncManager.syncValue(SYNC_KEY, 0, syncHandler);
        if (activeHandlerCallback != null) {
            activeHandlerCallback.accept(syncHandler);
        }
        subSyncManager.addCloseListener(player -> {
            syncHandler.unsubscribe();
            if (activeHandlerCallback != null) {
                activeHandlerCallback.accept(null);
            }
        });
        popup.onCloseAction(() -> {
            syncHandler.unsubscribe();
            if (activeHandlerCallback != null) {
                activeHandlerCallback.accept(null);
            }
        });

        BufferedMatrixWidget matrixWidget = new BufferedMatrixWidget(popup, readOnly);
        syncHandler.setClientListener(matrixWidget::updateSnapshot);
        popup.child(matrixWidget);

        String titleKey = readOnly
            ? "appcompat.pattern_hatch.panel.buffered.title_readonly"
            : "appcompat.pattern_hatch.panel.buffered.title";
        popup.child(IKey.lang(titleKey).asWidget().pos(BufferedMaterialsLayout.LEFT_PAD, BufferedMaterialsLayout.TITLE_Y));

        if (readOnly) {
            popup.child(PatternHatchGuiTextures.READONLY_BADGE.asWidget()
                .pos(BufferedMaterialsLayout.PANEL_WIDTH - BufferedMaterialsLayout.RIGHT_PAD - 12, 4)
                .size(12, 12));
        }

        return popup;
    }

    /**
     * Sub-panel variant that keeps the main pattern hatch panel interactive while open so players
     * can click Refund or the Buffered Materials toggle button without closing the popup first.
     */
    private static final class NonBlockingSubPanel extends ModularPanel {

        private NonBlockingSubPanel(String name) {
            super(name);
        }

        @Override
        public boolean disablePanelsBelow() {
            return false;
        }

        @Override
        public boolean closeOnOutOfBoundsClick() {
            return false;
        }
    }
}
