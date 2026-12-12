package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;

import java.util.List;

/**
 * Dual 5x4 scrollable matrix widget rendering buffered items (top) and fluids (bottom) with
 * independent thin 6px scrollbars, 0.5f AE-style corner badges, hover tooltips, and live height
 * expansion when either section exceeds 20 types.
 * <p>
 * Safe to instantiate on both physical sides; all client-only GL/FontRenderer/I18n calls live in
 * {@link PatternHatchClientRender}.
 */
public class BufferedMatrixWidget extends Widget<BufferedMatrixWidget> implements Interactable {

    private final ModularPanel hostPanel;
    private final boolean readOnly;

    private BufferedMaterialSnapshot snapshot = BufferedMaterialSnapshot.empty();
    private BufferedMaterialsLayout layout = BufferedMaterialsLayout.compute(0, 0);
    private int itemScrollRow;
    private int fluidScrollRow;
    private int draggingSection; // 0 = none, 1 = items, 2 = fluids
    private long lastHoverKey = Long.MIN_VALUE;

    public BufferedMatrixWidget(ModularPanel hostPanel, boolean readOnly) {
        this.hostPanel = hostPanel;
        this.readOnly = readOnly;
        this.pos(0, 0).size(BufferedMaterialsLayout.PANEL_WIDTH, this.layout.panelHeight());
        this.tooltipAutoUpdate(true);
        this.tooltipBuilder(tooltip -> {
            ModularGuiContext ctx = getContext();
            if (ctx == null) {
                return;
            }
            int mx = ctx.getMouseX();
            int my = ctx.getMouseY();
            BufferedMaterialSnapshot.ItemEntry item = findHoveredItem(mx, my);
            if (item != null) {
                List<String> lines = PatternHatchClientRender.buildItemTooltip(item, this.readOnly);
                for (int i = 0; i < lines.size(); i++) {
                    tooltip.addLine(lines.get(i));
                }
                return;
            }
            BufferedMaterialSnapshot.FluidEntry fluid = findHoveredFluid(mx, my);
            if (fluid != null) {
                List<String> lines = PatternHatchClientRender.buildFluidTooltip(fluid, this.readOnly);
                for (int i = 0; i < lines.size(); i++) {
                    tooltip.addLine(lines.get(i));
                }
            }
        });
    }

    /** Updates displayed snapshot, clamps both scroll offsets, and resizes host popup if row count changed. */
    public void updateSnapshot(BufferedMaterialSnapshot newSnapshot) {
        BufferedMaterialSnapshot safe = newSnapshot == null ? BufferedMaterialSnapshot.empty() : newSnapshot;
        BufferedMaterialsLayout newLayout = BufferedMaterialsLayout.compute(safe);
        boolean heightChanged = newLayout.panelHeight() != this.layout.panelHeight();

        this.snapshot = safe;
        this.layout = newLayout;
        this.itemScrollRow = BufferedMaterialsLayout.clampScrollRow(
            this.itemScrollRow, safe.itemTypeCount(), newLayout.itemRows());
        this.fluidScrollRow = BufferedMaterialsLayout.clampScrollRow(
            this.fluidScrollRow, safe.fluidTypeCount(), newLayout.fluidRows());
        this.lastHoverKey = Long.MIN_VALUE;
        this.markTooltipDirty();

        if (heightChanged) {
            this.height(newLayout.panelHeight());
            this.scheduleResize();
            if (this.hostPanel != null) {
                this.hostPanel.height(newLayout.panelHeight());
                this.hostPanel.scheduleResize();
            }
        }
    }

    public BufferedMaterialsLayout currentLayout() {
        return layout;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> widgetTheme) {
        WidgetTheme theme = widgetTheme.getTheme();
        int mx = context.getMouseX();
        int my = context.getMouseY();

        long hoverKey = computeHoverKey(mx, my);
        if (hoverKey != this.lastHoverKey) {
            this.lastHoverKey = hoverKey;
            this.markTooltipDirty();
        }

        // Items section header + 5xN grid + independent 6px scrollbar
        List<BufferedMaterialSnapshot.ItemEntry> items = this.snapshot.items();
        PatternHatchClientRender.drawSectionHeader(
            "appcompat.pattern_hatch.panel.buffered.items_header",
            items.size(),
            BufferedMaterialsLayout.LEFT_PAD,
            BufferedMaterialsLayout.ITEM_HEADER_Y
        );
        drawItemMatrix(context, theme, items, mx, my);

        int itemTotalRows = BufferedMaterialsLayout.totalRows(items.size());
        boolean itemBarHot = this.draggingSection == 1 || isOverScrollbar(mx, my,
            BufferedMaterialsLayout.ITEM_GRID_Y, this.layout.itemGridHeight());
        PatternHatchClientRender.drawThinScrollbar(
            BufferedMaterialsLayout.SCROLLBAR_X,
            BufferedMaterialsLayout.ITEM_GRID_Y,
            BufferedMaterialsLayout.SCROLLBAR_WIDTH,
            this.layout.itemGridHeight(),
            this.itemScrollRow,
            itemTotalRows,
            this.layout.itemRows(),
            itemBarHot
        );

        // Fluids section header + 5xN grid + independent 6px scrollbar
        List<BufferedMaterialSnapshot.FluidEntry> fluids = this.snapshot.fluids();
        PatternHatchClientRender.drawSectionHeader(
            "appcompat.pattern_hatch.panel.buffered.fluids_header",
            fluids.size(),
            BufferedMaterialsLayout.LEFT_PAD,
            this.layout.fluidHeaderY()
        );
        drawFluidMatrix(context, theme, fluids, mx, my);

        int fluidTotalRows = BufferedMaterialsLayout.totalRows(fluids.size());
        boolean fluidBarHot = this.draggingSection == 2 || isOverScrollbar(mx, my,
            this.layout.fluidGridY(), this.layout.fluidGridHeight());
        PatternHatchClientRender.drawThinScrollbar(
            BufferedMaterialsLayout.SCROLLBAR_X,
            this.layout.fluidGridY(),
            BufferedMaterialsLayout.SCROLLBAR_WIDTH,
            this.layout.fluidGridHeight(),
            this.fluidScrollRow,
            fluidTotalRows,
            this.layout.fluidRows(),
            fluidBarHot
        );
    }

    private void drawItemMatrix(ModularGuiContext context, WidgetTheme theme,
                                List<BufferedMaterialSnapshot.ItemEntry> items, int mx, int my) {
        int rows = this.layout.itemRows();
        int baseIdx = this.itemScrollRow * BufferedMaterialsLayout.COLUMNS;
        for (int r = 0; r < rows; r++) {
            int sy = BufferedMaterialsLayout.ITEM_GRID_Y + r * BufferedMaterialsLayout.CELL_SIZE;
            for (int c = 0; c < BufferedMaterialsLayout.COLUMNS; c++) {
                int sx = BufferedMaterialsLayout.LEFT_PAD + c * BufferedMaterialsLayout.CELL_SIZE;
                int idx = baseIdx + r * BufferedMaterialsLayout.COLUMNS + c;
                BufferedMaterialSnapshot.ItemEntry entry = idx < items.size() ? items.get(idx) : null;
                boolean hovered = isInsideCell(mx, my, sx, sy);
                PatternHatchClientRender.drawItemCell(context, theme, sx, sy, entry, hovered);
            }
        }
        if (items.isEmpty()) {
            PatternHatchClientRender.drawEmptyHint(
                BufferedMaterialsLayout.LEFT_PAD,
                BufferedMaterialsLayout.ITEM_GRID_Y,
                BufferedMaterialsLayout.GRID_WIDTH,
                this.layout.itemGridHeight()
            );
        }
    }

    private void drawFluidMatrix(ModularGuiContext context, WidgetTheme theme,
                                 List<BufferedMaterialSnapshot.FluidEntry> fluids, int mx, int my) {
        int rows = this.layout.fluidRows();
        int baseIdx = this.fluidScrollRow * BufferedMaterialsLayout.COLUMNS;
        for (int r = 0; r < rows; r++) {
            int sy = this.layout.fluidGridY() + r * BufferedMaterialsLayout.CELL_SIZE;
            for (int c = 0; c < BufferedMaterialsLayout.COLUMNS; c++) {
                int sx = BufferedMaterialsLayout.LEFT_PAD + c * BufferedMaterialsLayout.CELL_SIZE;
                int idx = baseIdx + r * BufferedMaterialsLayout.COLUMNS + c;
                BufferedMaterialSnapshot.FluidEntry entry = idx < fluids.size() ? fluids.get(idx) : null;
                boolean hovered = isInsideCell(mx, my, sx, sy);
                PatternHatchClientRender.drawFluidCell(context, theme, sx, sy, entry, hovered);
            }
        }
        if (fluids.isEmpty()) {
            PatternHatchClientRender.drawEmptyHint(
                BufferedMaterialsLayout.LEFT_PAD,
                this.layout.fluidGridY(),
                BufferedMaterialsLayout.GRID_WIDTH,
                this.layout.fluidGridHeight()
            );
        }
    }

    @Override
    public Result onMousePressed(int mouseButton) {
        if (mouseButton != 0) {
            return Result.IGNORE;
        }
        ModularGuiContext ctx = getContext();
        if (ctx == null) {
            return Result.IGNORE;
        }
        int mx = ctx.getMouseX();
        int my = ctx.getMouseY();
        if (isOverScrollbar(mx, my, BufferedMaterialsLayout.ITEM_GRID_Y, this.layout.itemGridHeight())) {
            this.draggingSection = 1;
            updateScrollFromMouseY(1, my);
            return Result.SUCCESS;
        }
        if (isOverScrollbar(mx, my, this.layout.fluidGridY(), this.layout.fluidGridHeight())) {
            this.draggingSection = 2;
            updateScrollFromMouseY(2, my);
            return Result.SUCCESS;
        }
        return Result.IGNORE;
    }

    @Override
    public void onMouseDrag(int mouseButton, long timeSinceClick) {
        if (this.draggingSection == 0) {
            return;
        }
        ModularGuiContext ctx = getContext();
        if (ctx != null) {
            updateScrollFromMouseY(this.draggingSection, ctx.getMouseY());
        }
    }

    @Override
    public boolean onMouseRelease(int mouseButton) {
        if (this.draggingSection != 0) {
            this.draggingSection = 0;
            return true;
        }
        return false;
    }

    @Override
    public boolean onMouseScroll(UpOrDown scrollDirection, int amount) {
        ModularGuiContext ctx = getContext();
        if (ctx == null) {
            return false;
        }
        int my = ctx.getMouseY();
        int delta = scrollDirection == UpOrDown.UP ? -1 : 1;
        if (my < this.layout.fluidHeaderY()) {
            int next = BufferedMaterialsLayout.clampScrollRow(
                this.itemScrollRow + delta, this.snapshot.itemTypeCount(), this.layout.itemRows());
            if (next != this.itemScrollRow) {
                this.itemScrollRow = next;
                this.markTooltipDirty();
            }
            return true;
        }
        int next = BufferedMaterialsLayout.clampScrollRow(
            this.fluidScrollRow + delta, this.snapshot.fluidTypeCount(), this.layout.fluidRows());
        if (next != this.fluidScrollRow) {
            this.fluidScrollRow = next;
            this.markTooltipDirty();
        }
        return true;
    }

    private void updateScrollFromMouseY(int section, int my) {
        int gridY = section == 1 ? BufferedMaterialsLayout.ITEM_GRID_Y : this.layout.fluidGridY();
        int gridH = section == 1 ? this.layout.itemGridHeight() : this.layout.fluidGridHeight();
        int count = section == 1 ? this.snapshot.itemTypeCount() : this.snapshot.fluidTypeCount();
        int visibleRows = section == 1 ? this.layout.itemRows() : this.layout.fluidRows();
        int maxScroll = BufferedMaterialsLayout.maxScrollRow(count, visibleRows);
        if (maxScroll <= 0 || gridH <= 2) {
            return;
        }
        float ratio = (float) (my - gridY) / (float) (gridH - 1);
        if (ratio < 0.0f) {
            ratio = 0.0f;
        } else if (ratio > 1.0f) {
            ratio = 1.0f;
        }
        int targetRow = Math.round(ratio * maxScroll);
        if (section == 1) {
            if (targetRow != this.itemScrollRow) {
                this.itemScrollRow = targetRow;
                this.markTooltipDirty();
            }
        } else {
            if (targetRow != this.fluidScrollRow) {
                this.fluidScrollRow = targetRow;
                this.markTooltipDirty();
            }
        }
    }

    private BufferedMaterialSnapshot.ItemEntry findHoveredItem(int mx, int my) {
        int idx = hoveredIndexInSection(mx, my,
            BufferedMaterialsLayout.ITEM_GRID_Y, this.layout.itemRows(), this.itemScrollRow);
        if (idx < 0 || idx >= this.snapshot.itemTypeCount()) {
            return null;
        }
        return this.snapshot.items().get(idx);
    }

    private BufferedMaterialSnapshot.FluidEntry findHoveredFluid(int mx, int my) {
        int idx = hoveredIndexInSection(mx, my,
            this.layout.fluidGridY(), this.layout.fluidRows(), this.fluidScrollRow);
        if (idx < 0 || idx >= this.snapshot.fluidTypeCount()) {
            return null;
        }
        return this.snapshot.fluids().get(idx);
    }

    private long computeHoverKey(int mx, int my) {
        int itemIdx = hoveredIndexInSection(mx, my,
            BufferedMaterialsLayout.ITEM_GRID_Y, this.layout.itemRows(), this.itemScrollRow);
        if (itemIdx >= 0) {
            return (1L << 32) | (itemIdx & 0xFFFFFFFFL);
        }
        int fluidIdx = hoveredIndexInSection(mx, my,
            this.layout.fluidGridY(), this.layout.fluidRows(), this.fluidScrollRow);
        if (fluidIdx >= 0) {
            return (2L << 32) | (fluidIdx & 0xFFFFFFFFL);
        }
        return -1L;
    }

    private static int hoveredIndexInSection(int mx, int my, int gridY, int visibleRows, int scrollRow) {
        int gridX = BufferedMaterialsLayout.LEFT_PAD;
        int gridW = BufferedMaterialsLayout.GRID_WIDTH;
        int gridH = visibleRows * BufferedMaterialsLayout.CELL_SIZE;
        if (mx < gridX || mx >= gridX + gridW || my < gridY || my >= gridY + gridH) {
            return -1;
        }
        int col = (mx - gridX) / BufferedMaterialsLayout.CELL_SIZE;
        int row = (my - gridY) / BufferedMaterialsLayout.CELL_SIZE;
        return (scrollRow + row) * BufferedMaterialsLayout.COLUMNS + col;
    }

    private static boolean isInsideCell(int mx, int my, int sx, int sy) {
        return mx >= sx && mx < sx + BufferedMaterialsLayout.CELL_SIZE
            && my >= sy && my < sy + BufferedMaterialsLayout.CELL_SIZE;
    }

    private static boolean isOverScrollbar(int mx, int my, int gridY, int gridH) {
        return mx >= BufferedMaterialsLayout.SCROLLBAR_X - 1
            && mx <= BufferedMaterialsLayout.SCROLLBAR_X + BufferedMaterialsLayout.SCROLLBAR_WIDTH + 1
            && my >= gridY && my < gridY + gridH;
    }
}
