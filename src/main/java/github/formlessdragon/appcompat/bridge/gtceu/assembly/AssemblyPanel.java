package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.api.gui.*;
import appeng.api.storage.data.IAEFluidStack;
import gregtech.client.utils.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import static github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyLayout.*;

final class AssemblyPanel extends Widget {
    final MEAssembly machine;
    final boolean input;
    static final int INK = 0x404040, GOLD = 0xFFCE79, BLUE = 0x88E3FF;

    AssemblyPanel(MEAssembly machine) {
        super(0, 0, machine instanceof MetaTileEntityMEInputAssembly ? INPUT_WIDTH : OUTPUT_WIDTH,
            machine instanceof MetaTileEntityMEInputAssembly ? INPUT_HEIGHT : OUTPUT_HEIGHT);
        this.machine = machine;
        this.input = machine instanceof MetaTileEntityMEInputAssembly;
    }

    @SideOnly(Side.CLIENT)
    static void white() {
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    @SideOnly(Side.CLIENT)
    static void drawFluid(IAEFluidStack fluid, int x, int y) {
        var stack = fluid.getFluidStack();
        // GT #2901 subtracts one from both dimensions before tiling the 16x16 sprite.
        RenderUtil.drawFluidForGui(stack, stack.amount, x, y, 17, 17);
    }

    @SideOnly(Side.CLIENT)
    static void label(String text, int x, int y, int width, int color, boolean center) {
        int length = Minecraft.getMinecraft().fontRenderer.getStringWidth(text);
        float scale = Math.min(1, (float)width / Math.max(1, length));
        drawStringSized(text, center ? x + (width - length * scale) / 2 : x, y, color, false, scale, false);
        white();
    }

    @SideOnly(Side.CLIENT)
    private static void panel(int x, int y, int width, int height, int fill, int border) {
        drawSolidRect(x, y, width, height, fill);
        drawSolidRect(x, y, width, 1, border);
        drawSolidRect(x, y + height - 1, width, 1, border);
        drawSolidRect(x, y, 1, height, border);
        drawSolidRect(x + width - 1, y, 1, height, border);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
        if (!input) return;
        int x = getPosition().x, y = getPosition().y;
        white();
        drawSolidRect(x + 6, y + 28, 160, 11, 0xff855927);
        drawSolidRect(x + 6, y + 39, 160, 74, 0xffd9cdb7);
        drawSolidRect(x + 190, y + 28, 160, 11, 0xff275e7b);
        drawSolidRect(x + 190, y + 39, 160, 74, 0xffb9cdd7);
        label(I18n.format("ac.me.item.config"), x + 8, y + 29, 72, 0xffffff, true);
        label(I18n.format("ac.me.item.stock"), x + 92, y + 29, 72, 0xffffff, true);
        label(I18n.format("ac.me.fluid.config"), x + 192, y + 29, 72, 0xffffff, true);
        label(I18n.format("ac.me.fluid.stock"), x + 276, y + 29, 72, 0xffffff, true);
        white();
        GuiTextures.ARROW_DOUBLE.draw(x + 77, y + 67, 18, 18);
        white();
        GuiTextures.ARROW_DOUBLE.draw(x + 261, y + 67, 18, 18);
        white();
        drawSolidRect(x + 166, y + 28, 24, 85, 0xffadb1b8);
        panel(x + 6, y + 114, 88, 88, 0xffe4d8c4, 0xff855927);
        panel(x + 262, y + 114, 88, 88, 0xffd5e4ea, 0xff275e7b);
        white();
    }
}
