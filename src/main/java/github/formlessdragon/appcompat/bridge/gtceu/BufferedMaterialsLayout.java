package github.formlessdragon.appcompat.bridge.gtceu;

/**
 * Pure pixel-layout calculator for the Buffered Materials popup panel anchored beside the 199x208
 * pattern input hatch / mirror UI.
 * <p>
 * Layout rules:
 * <ul>
 *     <li>Anchored 4px to the right of the 199px main panel, top-aligned ({@code x = 203, y = 0}).</li>
 *     <li>Compact right border ({@code 6px}) and thin vertical scrollbar ({@code 6px} wide) per matrix.</li>
 *     <li>Items (top) and fluids (bottom) each get an independent 5-column matrix with 4 default rows
 *     (20 visible cells) and an independent scrollbar.</li>
 *     <li>When items or fluids exceed 20 types, the overflowing matrix expands to 5 rows so the popup
 *     bottom aligns to at least {@code y = 201} (main panel's player inventory bottom edge, total
 *     panel height {@code 208px} when one section overflows, {@code 226px} when both overflow).</li>
 * </ul>
 */
public final class BufferedMaterialsLayout {

    public static final int MAIN_PANEL_WIDTH = 199;
    public static final int MAIN_PANEL_HEIGHT = 208;
    public static final int MAIN_PLAYER_INV_BOTTOM_Y = 201; // 208 - 7 bottom margin
    public static final int POPUP_GAP = 4;
    public static final int POPUP_LEFT_OFFSET = MAIN_PANEL_WIDTH + POPUP_GAP;

    public static final int COLUMNS = 5;
    public static final int DEFAULT_ROWS = 4;
    public static final int EXPANDED_ROWS = 5;
    public static final int DEFAULT_CAPACITY = COLUMNS * DEFAULT_ROWS; // 20
    public static final int CELL_SIZE = 18;

    public static final int LEFT_PAD = 6;
    public static final int GRID_WIDTH = COLUMNS * CELL_SIZE; // 90
    public static final int SCROLLBAR_GAP = 2;
    public static final int SCROLLBAR_WIDTH = 6; // thin 5~6px slider
    public static final int RIGHT_PAD = 6; // compact right border
    public static final int PANEL_WIDTH = LEFT_PAD + GRID_WIDTH + SCROLLBAR_GAP + SCROLLBAR_WIDTH + RIGHT_PAD; // 110
    public static final int SCROLLBAR_X = LEFT_PAD + GRID_WIDTH + SCROLLBAR_GAP; // 98

    public static final int TITLE_Y = 5;
    public static final int ITEM_HEADER_Y = 17;
    public static final int ITEM_GRID_Y = 26;
    public static final int SECTION_GAP = 3;
    public static final int HEADER_HEIGHT = 10;
    public static final int BOTTOM_PAD = 7;

    private final int itemRows;
    private final int fluidRows;
    private final int itemGridHeight;
    private final int fluidHeaderY;
    private final int fluidGridY;
    private final int fluidGridHeight;
    private final int contentBottomY;
    private final int panelHeight;

    private BufferedMaterialsLayout(int itemRows, int fluidRows) {
        this.itemRows = itemRows;
        this.fluidRows = fluidRows;
        this.itemGridHeight = itemRows * CELL_SIZE;
        this.fluidHeaderY = ITEM_GRID_Y + itemGridHeight + SECTION_GAP;
        this.fluidGridY = fluidHeaderY + HEADER_HEIGHT;
        this.fluidGridHeight = fluidRows * CELL_SIZE;
        this.contentBottomY = fluidGridY + fluidGridHeight;
        this.panelHeight = contentBottomY + BOTTOM_PAD;
    }

    public static BufferedMaterialsLayout compute(int itemTypeCount, int fluidTypeCount) {
        int items = itemTypeCount > DEFAULT_CAPACITY ? EXPANDED_ROWS : DEFAULT_ROWS;
        int fluids = fluidTypeCount > DEFAULT_CAPACITY ? EXPANDED_ROWS : DEFAULT_ROWS;
        return new BufferedMaterialsLayout(items, fluids);
    }

    public static BufferedMaterialsLayout compute(BufferedMaterialSnapshot snapshot) {
        if (snapshot == null) {
            return compute(0, 0);
        }
        return compute(snapshot.itemTypeCount(), snapshot.fluidTypeCount());
    }

    public static int totalRows(int entryCount) {
        if (entryCount <= 0) {
            return 0;
        }
        return (entryCount + COLUMNS - 1) / COLUMNS;
    }

    public static int maxScrollRow(int entryCount, int visibleRows) {
        return Math.max(0, totalRows(entryCount) - Math.max(1, visibleRows));
    }

    public static int clampScrollRow(int scrollRow, int entryCount, int visibleRows) {
        int max = maxScrollRow(entryCount, visibleRows);
        if (scrollRow <= 0) {
            return 0;
        }
        return Math.min(scrollRow, max);
    }

    public int itemRows() {
        return itemRows;
    }

    public int fluidRows() {
        return fluidRows;
    }

    public int itemGridHeight() {
        return itemGridHeight;
    }

    public int fluidHeaderY() {
        return fluidHeaderY;
    }

    public int fluidGridY() {
        return fluidGridY;
    }

    public int fluidGridHeight() {
        return fluidGridHeight;
    }

    public int contentBottomY() {
        return contentBottomY;
    }

    public int panelHeight() {
        return panelHeight;
    }

    public boolean isExpanded() {
        return itemRows > DEFAULT_ROWS || fluidRows > DEFAULT_ROWS;
    }
}
