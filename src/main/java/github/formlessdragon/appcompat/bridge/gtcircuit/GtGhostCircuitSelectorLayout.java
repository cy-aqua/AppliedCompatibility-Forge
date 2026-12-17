package github.formlessdragon.appcompat.bridge.gtcircuit;

import javax.annotation.Nullable;

/**
 * Pure geometry, hit-testing, and click/key interaction logic for the legacy MUI1 ghost circuit
 * selector modal overlay (item:149).
 * <p>
 * Mirrors GregTech #2901 MUI2 {@code GhostCircuitSlotWidget}'s {@code circuit_selector} popup
 * ({@code 176x120}, centered preview slot, 9x4 grid of circuits {@code 0..32}) plus a dedicated
 * Clear ({@code -1}) cell in the unoccupied bottom-right grid slot ({@code col=8, row=3}) and a
 * top-right close button.
 * <p>
 * Contains zero Minecraft client, OpenGL, or LWJGL references so it can be verified offline in
 * headless JUnit tests.
 */
public final class GtGhostCircuitSelectorLayout {

    public static final int PANEL_WIDTH = 176;
    public static final int PANEL_HEIGHT = 120;

    public static final int TITLE_OFFSET_X = 7;
    public static final int TITLE_OFFSET_Y = 6;

    public static final int PREVIEW_OFFSET_X = 79;
    public static final int PREVIEW_OFFSET_Y = 19;
    public static final int SLOT_SIZE = 18;

    public static final int CLOSE_OFFSET_X = 159;
    public static final int CLOSE_OFFSET_Y = 5;
    public static final int CLOSE_SIZE = 12;

    public static final int GRID_OFFSET_X = 7;
    public static final int GRID_OFFSET_Y = 41;
    public static final int GRID_COLS = 9;
    public static final int GRID_ROWS = 4;
    public static final int CIRCUIT_COUNT = 33; // 0..32 inclusive

    public static final int CLEAR_COL = 8;
    public static final int CLEAR_ROW = 3;

    public static final int KEY_ESCAPE = 1;

    public enum ClickOutcome {
        IGNORED,
        SELECTED_KEEP_OPEN,
        SELECTED_AND_CLOSED,
        CLOSED
    }

    private GtGhostCircuitSelectorLayout() {
    }

    public static int panelLeft(final int screenWidth) {
        return Math.max(0, (screenWidth - PANEL_WIDTH) / 2);
    }

    public static int panelTop(final int screenHeight) {
        return Math.max(0, (screenHeight - PANEL_HEIGHT) / 2);
    }

    public static int cellX(final int panelLeft, final int col) {
        return panelLeft + GRID_OFFSET_X + col * SLOT_SIZE;
    }

    public static int cellY(final int panelTop, final int row) {
        return panelTop + GRID_OFFSET_Y + row * SLOT_SIZE;
    }

    public static int circuitCol(final int circuitIndex) {
        return circuitIndex % GRID_COLS;
    }

    public static int circuitRow(final int circuitIndex) {
        return circuitIndex / GRID_COLS;
    }

    public static boolean isInsideRect(
        final int mouseX,
        final int mouseY,
        final int x,
        final int y,
        final int width,
        final int height
    ) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
    }

    public static boolean isInsidePanel(
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY
    ) {
        final int left = panelLeft(screenWidth);
        final int top = panelTop(screenHeight);
        return isInsideRect(mouseX, mouseY, left, top, PANEL_WIDTH, PANEL_HEIGHT);
    }

    public static boolean isOverCloseButton(
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY
    ) {
        final int left = panelLeft(screenWidth);
        final int top = panelTop(screenHeight);
        return isInsideRect(mouseX, mouseY, left + CLOSE_OFFSET_X, top + CLOSE_OFFSET_Y, CLOSE_SIZE, CLOSE_SIZE);
    }

    public static boolean isOverPreviewSlot(
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY
    ) {
        final int left = panelLeft(screenWidth);
        final int top = panelTop(screenHeight);
        return isInsideRect(mouseX, mouseY, left + PREVIEW_OFFSET_X, top + PREVIEW_OFFSET_Y, SLOT_SIZE, SLOT_SIZE);
    }

    public static boolean isOverClearCell(
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY
    ) {
        final int left = panelLeft(screenWidth);
        final int top = panelTop(screenHeight);
        return isInsideRect(
            mouseX,
            mouseY,
            cellX(left, CLEAR_COL),
            cellY(top, CLEAR_ROW),
            SLOT_SIZE,
            SLOT_SIZE
        );
    }

    /**
     * @return the hovered circuit index in {@code 0..32}, or {@code -1} if the cursor is not over a
     * circuit cell.
     */
    public static int circuitIndexAt(
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY
    ) {
        final int gridLeft = panelLeft(screenWidth) + GRID_OFFSET_X;
        final int gridTop = panelTop(screenHeight) + GRID_OFFSET_Y;
        final int relX = mouseX - gridLeft;
        final int relY = mouseY - gridTop;
        if (relX < 0 || relY < 0 || relX >= GRID_COLS * SLOT_SIZE || relY >= GRID_ROWS * SLOT_SIZE) {
            return -1;
        }
        final int col = relX / SLOT_SIZE;
        final int row = relY / SLOT_SIZE;
        final int index = row * GRID_COLS + col;
        return index >= 0 && index < CIRCUIT_COUNT ? index : -1;
    }

    /**
     * Dispatches a mouse click on the active modal selector overlay.
     * <ul>
     *     <li>Click outside the panel or left-click the close button: closes the overlay.</li>
     *     <li>Left-click a circuit cell ({@code 0..32}): applies that circuit; closes if
     *     {@code shiftDown} is {@code true}.</li>
     *     <li>Left-click the Clear cell or right-click the preview slot: clears circuit to
     *     {@code -1}; closes if {@code shiftDown} is {@code true}.</li>
     * </ul>
     */
    public static ClickOutcome handleMouseClick(
        @Nullable final GtGhostCircuitSlotTarget target,
        final int screenWidth,
        final int screenHeight,
        final int mouseX,
        final int mouseY,
        final int mouseButton,
        final boolean shiftDown
    ) {
        if (target == null) {
            return ClickOutcome.CLOSED;
        }
        if (!isInsidePanel(screenWidth, screenHeight, mouseX, mouseY)) {
            return ClickOutcome.CLOSED;
        }
        if (mouseButton == 0 && isOverCloseButton(screenWidth, screenHeight, mouseX, mouseY)) {
            return ClickOutcome.CLOSED;
        }
        if (mouseButton == 0) {
            final int circuitIndex = circuitIndexAt(screenWidth, screenHeight, mouseX, mouseY);
            if (circuitIndex >= 0) {
                if (target.appcompat$applyGhostCircuitSelection(circuitIndex)) {
                    return shiftDown ? ClickOutcome.SELECTED_AND_CLOSED : ClickOutcome.SELECTED_KEEP_OPEN;
                }
                return ClickOutcome.IGNORED;
            }
            if (isOverClearCell(screenWidth, screenHeight, mouseX, mouseY)) {
                if (target.appcompat$applyGhostCircuitSelection(GtGhostCircuitPacketCodec.NO_CONFIG)) {
                    return shiftDown ? ClickOutcome.SELECTED_AND_CLOSED : ClickOutcome.SELECTED_KEEP_OPEN;
                }
                return ClickOutcome.IGNORED;
            }
        } else if (mouseButton == 1 && isOverPreviewSlot(screenWidth, screenHeight, mouseX, mouseY)) {
            if (target.appcompat$applyGhostCircuitSelection(GtGhostCircuitPacketCodec.NO_CONFIG)) {
                return shiftDown ? ClickOutcome.SELECTED_AND_CLOSED : ClickOutcome.SELECTED_KEEP_OPEN;
            }
            return ClickOutcome.IGNORED;
        }
        return ClickOutcome.IGNORED;
    }

    public static boolean shouldCloseOnKey(final int keyCode, final int inventoryKeyCode) {
        return keyCode == KEY_ESCAPE || (inventoryKeyCode > 0 && keyCode == inventoryKeyCode);
    }
}
