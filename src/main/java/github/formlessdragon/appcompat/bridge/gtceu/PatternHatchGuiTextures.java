package github.formlessdragon.appcompat.bridge.gtceu;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.drawable.UITexture;
import net.minecraft.util.ResourceLocation;

/**
 * MUI2 textures and read-only overlay drawable for the pattern input hatch and mirror UIs.
 * <p>
 * Safe to load on both physical sides; client-only GL rendering is delegated lazily inside
 * {@link PatternHatchClientRender}.
 */
public final class PatternHatchGuiTextures {

    /** GT research station style semi-transparent dark-gray read-only mask. */
    public static final int READONLY_MASK_COLOR = 0x80404040;

    public static final UITexture BTN_REFUND_OVERLAY = UITexture.builder()
        .location(new ResourceLocation("appcompat", "textures/gui/btn_refund_materials_overlay.png"))
        .imageSize(18, 18)
        .fullImage()
        .build();

    public static final UITexture BTN_BUFFERED_IDLE = UITexture.builder()
        .location(new ResourceLocation("appcompat", "textures/gui/btn_buffered_materials_overlay.png"))
        .imageSize(18, 36)
        .subAreaXYWH(0, 0, 18, 18)
        .build();

    public static final UITexture BTN_BUFFERED_ACTIVE = UITexture.builder()
        .location(new ResourceLocation("appcompat", "textures/gui/btn_buffered_materials_overlay.png"))
        .imageSize(18, 36)
        .subAreaXYWH(0, 18, 18, 18)
        .build();

    public static final UITexture BTN_LOCATE_OVERLAY = UITexture.builder()
        .location(new ResourceLocation("appcompat", "textures/gui/btn_locate_master_overlay.png"))
        .imageSize(18, 18)
        .fullImage()
        .build();

    public static final UITexture READONLY_BADGE = UITexture.builder()
        .location(new ResourceLocation("appcompat", "textures/gui/readonly_badge.png"))
        .imageSize(12, 12)
        .fullImage()
        .build();

    /** Draws {@code GuiDraw.drawRect(x, y, width, height, 0x80404040)} above rendered slot items. */
    public static final IDrawable READONLY_SLOT_MASK = (context, x, y, width, height, widgetTheme) ->
        PatternHatchClientRender.drawReadOnlySlotMask(x, y, width, height);

    private PatternHatchGuiTextures() {
    }
}
