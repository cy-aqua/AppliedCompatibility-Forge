package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.api.gui.GuiTextures;
import gregtech.api.gui.IRenderContext;
import gregtech.api.gui.widgets.ToggleButtonWidget;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

final class PowerButton extends ToggleButtonWidget {
    private final MEAssembly machine;

    PowerButton(int x, int y, int width, int height, MEAssembly machine) {
        super(x, y, width, height, machine::isWorkingEnabled, machine::setWorkingEnabled);
        this.machine = machine;
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
        if (!isVisible()) return;
        Position pos = getPosition();
        Size size = getSize();
        double v = isPressed ? 0.5 : 0.0;
        GlStateManager.color(1F, 1F, 1F, 1F);
        GuiTextures.TOGGLE_BUTTON_BACK.drawSubArea(pos.x, pos.y, size.width, size.height, 0.0, v, 1.0, 0.5);
        GlStateManager.color(1F, 1F, 1F, 1F);
        GuiTextures.BUTTON_POWER.drawSubArea(pos.x, pos.y, size.width, size.height, 0.0, v, 1.0, 0.5);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    @Override public void handleClientAction(int id, PacketBuffer buffer) {
        if (id != 1 || buffer.readableBytes() < 1) return;
        if (gui == null || gui.entityPlayer == null || !machine.editable(gui.entityPlayer)) return;
        super.handleClientAction(id, buffer);
    }
}
