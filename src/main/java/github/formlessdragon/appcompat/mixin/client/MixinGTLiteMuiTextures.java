package github.formlessdragon.appcompat.mixin.client;

import com.cleanroommc.modularui.drawable.UITexture;
import gregtechlite.gtlitecore.api.gui.GTLiteMuiTextures;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Points gtlitecore's pattern overlay at the Supergiant-style sprite shipped by this mod.
 * <p>
 * The ME crafting pattern input hatch and mirror draw their empty slot with
 * {@code GTLiteMuiTextures.PATTERN_OVERLAY}; swapping the single texture field after its class
 * initializer runs updates both machines without touching the gtlitecore jar.
 */
@Mixin(value = GTLiteMuiTextures.class, remap = false)
public class MixinGTLiteMuiTextures {

    private static final ResourceLocation APPCOMPAT$SUPERGIANT_PATTERN_OVERLAY =
        new ResourceLocation("appcompat", "textures/gui/overlay/supergiant_pattern_overlay.png");

    @Shadow
    @Final
    @Mutable
    private static UITexture PATTERN_OVERLAY;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void appcompat$useSupergiantPatternOverlay(CallbackInfo ci) {
        PATTERN_OVERLAY = UITexture.builder()
                                     .location(APPCOMPAT$SUPERGIANT_PATTERN_OVERLAY)
                                     .imageSize(18, 18)
                                     .fullImage()
                                     .build();
    }
}
