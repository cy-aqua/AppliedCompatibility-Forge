package github.formlessdragon.appcompat.bridge.gtcircuit.client;

import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitOverlayHost;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitPacketCodec;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSelectorLayout;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSelectorLayout.ClickOutcome;
import github.formlessdragon.appcompat.bridge.gtcircuit.GtGhostCircuitSlotTarget;
import gregtech.api.gui.GuiTextures;
import gregtech.api.recipes.ingredients.IntCircuitIngredient;
import gregtech.client.utils.TooltipHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.RenderItem;
import net.minecraft.client.resources.I18n;
import net.minecraft.init.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.client.config.GuiUtils;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Strictly client-side bridge for rendering and driving the legacy MUI1 ghost-circuit selector
 * modal overlay hosted inside {@code ModularUIGui} (item:149).
 * <p>
 * Referenced ONLY by client-only mixins ({@code MixinGhostCircuitSlotWidget} and
 * {@code MixinModularUIGui}) listed under {@code "client"} in {@code appcompat.gtcircuit.mixin.json},
 * so dedicated servers never load or link this class.
 */
@SideOnly(Side.CLIENT)
public final class GtGhostCircuitSelectorClientBridge {

    private static final int COLOR_BACKDROP = 0x80000000;
    private static final int COLOR_TITLE = 0x404040;
    private static final int COLOR_CLOSE_TEXT = 0xFF404040;
    private static final int COLOR_CLOSE_TEXT_HOVER = 0xFFFFFFFF;
    private static final int COLOR_CLOSE_BG = 0x40000000;
    private static final int COLOR_CLOSE_BG_HOVER = 0xCCAA3333;
    private static final int COLOR_CLEAR_MARK = 0xFFCC4444;
    private static final int COLOR_SELECTED_BORDER = 0xFF55FF55;
    private static final int COLOR_SLOT_HOVER = 0x80FFFFFF;

    private static ItemStack[] cachedCircuitStacks;

    private GtGhostCircuitSelectorClientBridge() {
    }

    public static void openSelector(@Nullable final GtGhostCircuitSlotTarget target) {
        if (target == null) {
            return;
        }
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        final GuiScreen screen = mc.currentScreen;
        if (screen instanceof GtGhostCircuitOverlayHost host) {
            host.appcompat$openGhostCircuitSelector(target);
            playClickSound(mc);
        }
    }

    /**
     * Handles a mouse click while the selector overlay is active.
     *
     * @return {@code true} if the overlay should now close; {@code false} to keep it open.
     */
    public static boolean handleOverlayMouseClick(
        @Nullable final GuiScreen screen,
        @Nullable final GtGhostCircuitSlotTarget target,
        final int mouseX,
        final int mouseY,
        final int mouseButton
    ) {
        if (screen == null || target == null) {
            return true;
        }
        final ClickOutcome outcome = GtGhostCircuitSelectorLayout.handleMouseClick(
            target,
            screen.width,
            screen.height,
            mouseX,
            mouseY,
            mouseButton,
            TooltipHelper.isShiftDown()
        );
        if (outcome != ClickOutcome.IGNORED) {
            playClickSound(Minecraft.getMinecraft());
        }
        return outcome == ClickOutcome.CLOSED || outcome == ClickOutcome.SELECTED_AND_CLOSED;
    }

    public static boolean shouldCloseOnKey(final int keyCode) {
        int inventoryKeyCode = -1;
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.gameSettings != null && mc.gameSettings.keyBindInventory != null) {
            inventoryKeyCode = mc.gameSettings.keyBindInventory.getKeyCode();
        }
        return GtGhostCircuitSelectorLayout.shouldCloseOnKey(keyCode, inventoryKeyCode);
    }

    public static void renderOverlay(
        @Nullable final GuiScreen screen,
        @Nullable final GtGhostCircuitSlotTarget target,
        final int mouseX,
        final int mouseY
    ) {
        if (screen == null || target == null) {
            return;
        }
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        final FontRenderer font = mc.fontRenderer;
        final RenderItem renderItem = mc.getRenderItem();
        if (font == null || renderItem == null) {
            return;
        }

        final int screenW = screen.width;
        final int screenH = screen.height;
        final int panelLeft = GtGhostCircuitSelectorLayout.panelLeft(screenW);
        final int panelTop = GtGhostCircuitSelectorLayout.panelTop(screenH);
        final int currentCircuit = target.appcompat$getGhostCircuitValue();
        final ItemStack[] circuitStacks = getCircuitStacks();

        final int hoveredCircuit = GtGhostCircuitSelectorLayout.circuitIndexAt(screenW, screenH, mouseX, mouseY);
        final boolean hoverClear = GtGhostCircuitSelectorLayout.isOverClearCell(screenW, screenH, mouseX, mouseY);
        final boolean hoverPreview = GtGhostCircuitSelectorLayout.isOverPreviewSlot(screenW, screenH, mouseX, mouseY);
        final boolean hoverClose = GtGhostCircuitSelectorLayout.isOverCloseButton(screenW, screenH, mouseX, mouseY);

        GlStateManager.pushMatrix();
        GlStateManager.translate(0.0F, 0.0F, 300.0F);
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();
        GlStateManager.enableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        // 1. Dim backdrop + GregTech popup background
        Gui.drawRect(0, 0, screenW, screenH, COLOR_BACKDROP);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiTextures.BORDERED_BACKGROUND.draw(
            panelLeft,
            panelTop,
            GtGhostCircuitSelectorLayout.PANEL_WIDTH,
            GtGhostCircuitSelectorLayout.PANEL_HEIGHT
        );

        // 2. Title + close button
        final String title = I18n.format("metaitem.circuit.integrated.gui");
        font.drawString(
            title,
            panelLeft + GtGhostCircuitSelectorLayout.TITLE_OFFSET_X,
            panelTop + GtGhostCircuitSelectorLayout.TITLE_OFFSET_Y,
            COLOR_TITLE
        );

        final int closeX = panelLeft + GtGhostCircuitSelectorLayout.CLOSE_OFFSET_X;
        final int closeY = panelTop + GtGhostCircuitSelectorLayout.CLOSE_OFFSET_Y;
        final int closeSize = GtGhostCircuitSelectorLayout.CLOSE_SIZE;
        Gui.drawRect(
            closeX,
            closeY,
            closeX + closeSize,
            closeY + closeSize,
            hoverClose ? COLOR_CLOSE_BG_HOVER : COLOR_CLOSE_BG
        );
        font.drawString(
            "x",
            closeX + (closeSize - font.getStringWidth("x")) / 2,
            closeY + 2,
            hoverClose ? COLOR_CLOSE_TEXT_HOVER : COLOR_CLOSE_TEXT
        );

        // 3. Preview slot background
        final int previewX = panelLeft + GtGhostCircuitSelectorLayout.PREVIEW_OFFSET_X;
        final int previewY = panelTop + GtGhostCircuitSelectorLayout.PREVIEW_OFFSET_Y;
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiTextures.SLOT.draw(previewX, previewY, GtGhostCircuitSelectorLayout.SLOT_SIZE, GtGhostCircuitSelectorLayout.SLOT_SIZE);
        GuiTextures.INT_CIRCUIT_OVERLAY.draw(previewX, previewY, GtGhostCircuitSelectorLayout.SLOT_SIZE, GtGhostCircuitSelectorLayout.SLOT_SIZE);

        // 4. 9x4 circuit grid backgrounds (0..32) + Clear cell at bottom-right
        for (int i = 0; i < GtGhostCircuitSelectorLayout.CIRCUIT_COUNT; i++) {
            final int cx = GtGhostCircuitSelectorLayout.cellX(panelLeft, GtGhostCircuitSelectorLayout.circuitCol(i));
            final int cy = GtGhostCircuitSelectorLayout.cellY(panelTop, GtGhostCircuitSelectorLayout.circuitRow(i));
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GuiTextures.SLOT.draw(cx, cy, GtGhostCircuitSelectorLayout.SLOT_SIZE, GtGhostCircuitSelectorLayout.SLOT_SIZE);
        }
        final int clearX = GtGhostCircuitSelectorLayout.cellX(panelLeft, GtGhostCircuitSelectorLayout.CLEAR_COL);
        final int clearY = GtGhostCircuitSelectorLayout.cellY(panelTop, GtGhostCircuitSelectorLayout.CLEAR_ROW);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GuiTextures.SLOT.draw(clearX, clearY, GtGhostCircuitSelectorLayout.SLOT_SIZE, GtGhostCircuitSelectorLayout.SLOT_SIZE);
        font.drawString(
            "X",
            clearX + (GtGhostCircuitSelectorLayout.SLOT_SIZE - font.getStringWidth("X")) / 2,
            clearY + 5,
            COLOR_CLEAR_MARK
        );

        // 5. Render circuit item stacks
        final float prevZLevel = renderItem.zLevel;
        renderItem.zLevel = 0.0F;
        RenderHelper.enableGUIStandardItemLighting();
        GlStateManager.enableDepth();
        GlStateManager.enableRescaleNormal();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);

        if (currentCircuit >= GtGhostCircuitPacketCodec.CIRCUIT_MIN
            && currentCircuit <= GtGhostCircuitPacketCodec.CIRCUIT_MAX) {
            renderCircuitStack(renderItem, font, circuitStacks[currentCircuit], previewX + 1, previewY + 1);
        }
        for (int i = 0; i < GtGhostCircuitSelectorLayout.CIRCUIT_COUNT; i++) {
            final int cx = GtGhostCircuitSelectorLayout.cellX(panelLeft, GtGhostCircuitSelectorLayout.circuitCol(i));
            final int cy = GtGhostCircuitSelectorLayout.cellY(panelTop, GtGhostCircuitSelectorLayout.circuitRow(i));
            renderCircuitStack(renderItem, font, circuitStacks[i], cx + 1, cy + 1);
        }

        renderItem.zLevel = prevZLevel;
        RenderHelper.disableStandardItemLighting();
        GlStateManager.disableRescaleNormal();
        GlStateManager.disableLighting();
        GlStateManager.disableDepth();

        // 6. Active selection border + slot hover highlight above items
        GlStateManager.pushMatrix();
        GlStateManager.translate(0.0F, 0.0F, 200.0F);
        if (currentCircuit >= GtGhostCircuitPacketCodec.CIRCUIT_MIN
            && currentCircuit <= GtGhostCircuitPacketCodec.CIRCUIT_MAX) {
            final int selX = GtGhostCircuitSelectorLayout.cellX(panelLeft, GtGhostCircuitSelectorLayout.circuitCol(currentCircuit));
            final int selY = GtGhostCircuitSelectorLayout.cellY(panelTop, GtGhostCircuitSelectorLayout.circuitRow(currentCircuit));
            drawRectOutline(selX + 1, selY + 1, 16, 16, COLOR_SELECTED_BORDER);
        }
        if (hoveredCircuit >= 0) {
            final int hx = GtGhostCircuitSelectorLayout.cellX(panelLeft, GtGhostCircuitSelectorLayout.circuitCol(hoveredCircuit));
            final int hy = GtGhostCircuitSelectorLayout.cellY(panelTop, GtGhostCircuitSelectorLayout.circuitRow(hoveredCircuit));
            Gui.drawRect(hx + 1, hy + 1, hx + 17, hy + 17, COLOR_SLOT_HOVER);
        } else if (hoverClear) {
            Gui.drawRect(clearX + 1, clearY + 1, clearX + 17, clearY + 17, COLOR_SLOT_HOVER);
        } else if (hoverPreview) {
            Gui.drawRect(previewX + 1, previewY + 1, previewX + 17, previewY + 17, COLOR_SLOT_HOVER);
        }
        GlStateManager.popMatrix();

        // Restore GL state cleanly before tooltip pass
        GlStateManager.enableDepth();
        GlStateManager.enableLighting();
        RenderHelper.enableStandardItemLighting();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();

        // 7. Hover tooltip (drawn outside extra Z-translate so Forge/ScalingGUIs renders normally)
        if (hoveredCircuit >= 0) {
            final List<String> lines = new ArrayList<>(2);
            final ItemStack stack = circuitStacks[hoveredCircuit];
            lines.add(stack != null && !stack.isEmpty()
                ? stack.getDisplayName() + " (#" + hoveredCircuit + ")"
                : "#" + hoveredCircuit);
            GuiUtils.drawHoveringText(lines, mouseX, mouseY, screenW, screenH, -1, font);
        } else if (hoverClear) {
            final List<String> lines = new ArrayList<>(1);
            lines.add(I18n.format("gregtech.gui.configurator_slot.no_value"));
            GuiUtils.drawHoveringText(lines, mouseX, mouseY, screenW, screenH, -1, font);
        } else if (hoverPreview) {
            final List<String> lines = new ArrayList<>(1);
            final String valueLabel = currentCircuit == GtGhostCircuitPacketCodec.NO_CONFIG
                ? I18n.format("gregtech.gui.configurator_slot.no_value")
                : String.valueOf(currentCircuit);
            lines.add(I18n.format("metaitem.circuit.integrated.name") + ": " + valueLabel);
            GuiUtils.drawHoveringText(lines, mouseX, mouseY, screenW, screenH, -1, font);
        }
    }

    private static void renderCircuitStack(
        final RenderItem renderItem,
        final FontRenderer font,
        @Nullable final ItemStack stack,
        final int x,
        final int y
    ) {
        if (stack == null || stack.isEmpty()) {
            return;
        }
        renderItem.renderItemAndEffectIntoGUI(stack, x, y);
        renderItem.renderItemOverlayIntoGUI(font, stack, x, y, null);
    }

    private static void drawRectOutline(
        final int x,
        final int y,
        final int width,
        final int height,
        final int color
    ) {
        Gui.drawRect(x, y, x + width, y + 1, color);
        Gui.drawRect(x, y + height - 1, x + width, y + height, color);
        Gui.drawRect(x, y, x + 1, y + height, color);
        Gui.drawRect(x + width - 1, y, x + width, y + height, color);
    }

    private static ItemStack[] getCircuitStacks() {
        if (cachedCircuitStacks == null) {
            final ItemStack[] stacks = new ItemStack[GtGhostCircuitSelectorLayout.CIRCUIT_COUNT];
            for (int i = 0; i < stacks.length; i++) {
                stacks[i] = IntCircuitIngredient.getIntegratedCircuit(i);
            }
            cachedCircuitStacks = stacks;
        }
        return cachedCircuitStacks;
    }

    private static void playClickSound(@Nullable final Minecraft mc) {
        if (mc == null) {
            return;
        }
        try {
            if (mc.getSoundHandler() != null && SoundEvents.UI_BUTTON_CLICK != null) {
                mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            }
        } catch (final Throwable ignored) {
            // Sound is best-effort only; never block circuit selection.
        }
    }
}
