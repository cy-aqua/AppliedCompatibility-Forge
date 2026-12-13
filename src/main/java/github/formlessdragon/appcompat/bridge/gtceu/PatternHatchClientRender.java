package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.theme.WidgetTheme;
import gregtech.api.mui.GTGuiTextures;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.text.TextFormatting;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Client-only rendering routines for the pattern hatch / mirror read-only mask and the dual 5x4
 * buffered materials matrix widget.
 */
@SideOnly(Side.CLIENT)
public final class PatternHatchClientRender {

    private static final int HOVER_HIGHLIGHT_COLOR = 0x80FFFFFF;
    private static final int SECTION_TEXT_COLOR = 0x404040;
    static final int EMPTY_TEXT_COLOR = 0xFFE6E6E6;
    static final int EMPTY_BG_COLOR = 0xC01E1E1E;
    static final int EMPTY_BG_PAD_X = 6;
    static final int EMPTY_BG_PAD_Y = 3;
    private static final int TRACK_BG = 0xFF555555;
    private static final int TRACK_BORDER_DARK = 0xFF373737;
    private static final int TRACK_BORDER_LIGHT = 0xFFFFFFFF;
    private static final int THUMB_IDLE = 0xFFC6C6C6;
    private static final int THUMB_ACTIVE = 0xFFE4E4E4;
    private static final int THUMB_DISABLED = 0xFF7B7B7B;
    private static final int THUMB_SHADOW = 0xFF555555;

    private PatternHatchClientRender() {
    }

    /**
     * Draws GT research-station style {@code 0x80404040} read-only mask over an 18x18 slot or button.
     * Temporarily disables depth testing so the mask sits cleanly above 3D item icons.
     */
    public static void drawReadOnlySlotMask(int x, int y, int width, int height) {
        boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();
            GuiDraw.drawRect(x, y, width, height, PatternHatchGuiTextures.READONLY_MASK_COLOR);
        } finally {
            restoreGlEnableState(wasLighting, wasDepth, wasBlend, wasAlpha, wasTexture2D);
            GlStateManager.resetColor();
            GL11.glPopAttrib();
        }
    }

    /** Draws a section header such as "物品 · 17 种" or "流体 · 5 种". */
    public static void drawSectionHeader(String langKey, int count, int x, int y) {
        FontRenderer fr = Minecraft.getMinecraft().fontRenderer;
        String text = I18n.format(langKey, Integer.toString(count));
        fr.drawString(text, x, y, SECTION_TEXT_COLOR, false);
    }

    /** Draws an item matrix cell with GT slot background, item icon, optional hover tint, and 0.5f AE badge. */
    public static void drawItemCell(GuiContext context, WidgetTheme theme, int sx, int sy,
                                    BufferedMaterialSnapshot.ItemEntry entry, boolean hovered) {
        GTGuiTextures.SLOT.draw(context, sx, sy, BufferedMaterialsLayout.CELL_SIZE, BufferedMaterialsLayout.CELL_SIZE, theme);
        if (entry != null) {
            ItemStack sample = entry.sampleStack();
            GuiDraw.drawItem(sample, sx + 1, sy + 1, 16, 16, 0);
            if (hovered) {
                drawCellHover(sx, sy);
            }
            drawCornerBadge(sx, sy, FluidAmountFormatter.formatCompactItemBadge(entry.amount()));
        } else if (hovered) {
            drawCellHover(sx, sy);
        }
    }

    /** Draws a fluid matrix cell with GT slot background, full 16x16 fluid texture, hover tint, and 0.5f bucket badge. */
    public static void drawFluidCell(GuiContext context, WidgetTheme theme, int sx, int sy,
                                     BufferedMaterialSnapshot.FluidEntry entry, boolean hovered) {
        GTGuiTextures.SLOT.draw(context, sx, sy, BufferedMaterialsLayout.CELL_SIZE, BufferedMaterialsLayout.CELL_SIZE, theme);
        if (entry != null) {
            FluidStack sample = entry.sampleStack();
            GuiDraw.drawFluidTexture(sample, sx + 1, sy + 1, 16, 16, 0);
            if (hovered) {
                drawCellHover(sx, sy);
            }
            drawCornerBadge(sx, sy, FluidAmountFormatter.formatCompactBucketBadge(entry.amountMb()));
        } else if (hovered) {
            drawCellHover(sx, sy);
        }
    }

    /**
     * Draws a high-contrast "Empty" / "无滞留" label with a centered semi-transparent dark backdrop
     * and drop shadow inside an empty section matrix so slot borders never obscure the text.
     */
    public static void drawEmptyHint(int gridX, int gridY, int gridW, int gridH) {
        FontRenderer fr = Minecraft.getMinecraft().fontRenderer;
        if (fr == null) {
            return;
        }
        String text = I18n.format("appcompat.pattern_hatch.panel.buffered.empty");
        if (text == null || text.isEmpty()) {
            return;
        }
        int textW = fr.getStringWidth(text);
        int[] bounds = computeEmptyHintBounds(gridX, gridY, gridW, gridH, textW, fr.FONT_HEIGHT);
        int bgX = bounds[0];
        int bgY = bounds[1];
        int bgW = bounds[2];
        int bgH = bounds[3];
        int textX = bounds[4];
        int textY = bounds[5];

        boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();
            if (bgW > 0 && bgH > 0) {
                GuiDraw.drawRect(bgX, bgY, bgW, bgH, EMPTY_BG_COLOR);
            }
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            fr.drawStringWithShadow(text, textX, textY, EMPTY_TEXT_COLOR);
        } finally {
            restoreGlEnableState(wasLighting, wasDepth, wasBlend, wasAlpha, wasTexture2D);
            GlStateManager.resetColor();
            GL11.glPopAttrib();
        }
    }

    /**
     * Computes centered backdrop rectangle and text coordinates for {@link #drawEmptyHint}:
     * {@code [bgX, bgY, bgW, bgH, textX, textY]}.
     */
    static int[] computeEmptyHintBounds(int gridX, int gridY, int gridW, int gridH, int textW, int fontHeight) {
        int bgW = Math.min(Math.max(0, gridW - 4), Math.max(0, textW) + EMPTY_BG_PAD_X * 2);
        int bgH = Math.min(Math.max(0, gridH - 4), Math.max(0, fontHeight) + EMPTY_BG_PAD_Y * 2);
        int bgX = gridX + (gridW - bgW) / 2;
        int bgY = gridY + (gridH - bgH) / 2;
        int textX = gridX + (gridW - textW) / 2;
        int textY = gridY + (gridH - fontHeight) / 2;
        return new int[] { bgX, bgY, bgW, bgH, textX, textY };
    }

    /** Draws a thin (6px) vertical scrollbar with proportional thumb. */
    public static void drawThinScrollbar(int x, int y, int width, int height,
                                         int scrollRow, int totalRows, int visibleRows,
                                         boolean hoveredOrDragging) {
        // Recessed 1px border track
        GuiDraw.drawRect(x, y, width, height, TRACK_BORDER_DARK);
        GuiDraw.drawRect(x + 1, y + 1, width - 1, height - 1, TRACK_BORDER_LIGHT);
        GuiDraw.drawRect(x + 1, y + 1, width - 2, height - 2, TRACK_BG);

        int innerX = x + 1;
        int innerY = y + 1;
        int innerW = Math.max(2, width - 2);
        int innerH = Math.max(4, height - 2);

        if (totalRows <= visibleRows) {
            // Disabled static thumb filling track softly
            GuiDraw.drawRect(innerX, innerY, innerW, innerH, THUMB_DISABLED);
            return;
        }

        int thumbH = Math.max(12, (int) ((long) visibleRows * innerH / totalRows));
        if (thumbH > innerH) {
            thumbH = innerH;
        }
        int maxScroll = totalRows - visibleRows;
        int travel = innerH - thumbH;
        int thumbY = innerY + (maxScroll > 0 ? (int) ((long) scrollRow * travel / maxScroll) : 0);

        int fill = hoveredOrDragging ? THUMB_ACTIVE : THUMB_IDLE;
        GuiDraw.drawRect(innerX, thumbY, innerW, thumbH, THUMB_SHADOW);
        GuiDraw.drawRect(innerX, thumbY, Math.max(1, innerW - 1), Math.max(1, thumbH - 1), fill);
    }

    /** Builds hover tooltip lines for a buffered item cell. */
    public static List<String> buildItemTooltip(BufferedMaterialSnapshot.ItemEntry entry, boolean readOnly) {
        List<String> lines = new ArrayList<>(3);
        ItemStack sample = entry.sampleStack();
        lines.add(sample.getDisplayName());
        lines.add(TextFormatting.GRAY + I18n.format(
            "appcompat.pattern_hatch.panel.buffered.item_amount",
            FluidAmountFormatter.formatGroupedLong(entry.amount())
        ));
        if (readOnly) {
            lines.add(TextFormatting.DARK_GRAY + I18n.format("appcompat.pattern_hatch.panel.buffered.readonly_hint"));
        }
        return lines;
    }

    /** Builds hover tooltip lines for a buffered fluid cell. */
    public static List<String> buildFluidTooltip(BufferedMaterialSnapshot.FluidEntry entry, boolean readOnly) {
        List<String> lines = new ArrayList<>(3);
        FluidStack sample = entry.sampleStack();
        lines.add(sample.getLocalizedName());
        lines.add(TextFormatting.GRAY + I18n.format(
            "appcompat.pattern_hatch.panel.buffered.fluid_amount",
            FluidAmountFormatter.formatBuckets(entry.amountMb())
        ));
        if (readOnly) {
            lines.add(TextFormatting.DARK_GRAY + I18n.format("appcompat.pattern_hatch.panel.buffered.readonly_hint"));
        }
        return lines;
    }

    private static void drawCellHover(int sx, int sy) {
        boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GlStateManager.enableBlend();
            GuiDraw.drawRect(sx + 1, sy + 1, 16, 16, HOVER_HIGHLIGHT_COLOR);
        } finally {
            restoreGlEnableState(wasLighting, wasDepth, wasBlend, wasAlpha, wasTexture2D);
            GlStateManager.resetColor();
            GL11.glPopAttrib();
        }
    }

    /** AE2-style 0.5f scaled white + shadow corner count badge aligned to bottom-right inside cell. */
    private static void drawCornerBadge(int sx, int sy, String badge) {
        if (badge == null || badge.isEmpty()) {
            return;
        }
        FontRenderer fr = Minecraft.getMinecraft().fontRenderer;
        boolean wasLighting = GL11.glIsEnabled(GL11.GL_LIGHTING);
        boolean wasDepth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        boolean wasBlend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean wasAlpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST);
        boolean wasTexture2D = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableLighting();
            GlStateManager.disableDepth();
            GlStateManager.disableBlend();
            GlStateManager.scale(0.5f, 0.5f, 1.0f);
            int textWidth = fr.getStringWidth(badge);
            int drawX = (sx + 16) * 2 - textWidth;
            int drawY = (sy + 16) * 2 - fr.FONT_HEIGHT;
            fr.drawStringWithShadow(badge, drawX, drawY, 0xFFFFFF);
        } finally {
            GlStateManager.popMatrix();
            restoreGlEnableState(wasLighting, wasDepth, wasBlend, wasAlpha, wasTexture2D);
            GlStateManager.resetColor();
            GL11.glPopAttrib();
        }
    }

    private static void restoreGlEnableState(boolean lighting, boolean depth, boolean blend,
                                             boolean alpha, boolean texture2D) {
        if (lighting) {
            GlStateManager.enableLighting();
        } else {
            GlStateManager.disableLighting();
        }
        if (depth) {
            GlStateManager.enableDepth();
        } else {
            GlStateManager.disableDepth();
        }
        if (blend) {
            GlStateManager.enableBlend();
        } else {
            GlStateManager.disableBlend();
        }
        if (alpha) {
            GlStateManager.enableAlpha();
        } else {
            GlStateManager.disableAlpha();
        }
        if (texture2D) {
            GlStateManager.enableTexture2D();
        } else {
            GlStateManager.disableTexture2D();
        }
    }
}
