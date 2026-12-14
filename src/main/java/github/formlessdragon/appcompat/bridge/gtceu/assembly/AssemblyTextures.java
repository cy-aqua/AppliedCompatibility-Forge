package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.client.renderer.texture.cube.SimpleOverlayRenderer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
public final class AssemblyTextures {
    static final SimpleOverlayRenderer INPUT = new SimpleOverlayRenderer("appcompat:me_input_assembly_front_v3");
    static final SimpleOverlayRenderer OUTPUT = new SimpleOverlayRenderer("appcompat:me_output_assembly_front_v3");

    public static void init() {
        // Force icon registration before atlas stitching.
    }
}
