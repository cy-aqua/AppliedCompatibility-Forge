package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.*;
import gregtech.api.gui.*;
import gregtech.client.utils.RenderUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

final class AssemblyPanel extends Widget {
    final MEAssembly machine;
    final boolean input;
    static final int INK = 0x303035, GOLD = 0xFFCE79, BLUE = 0x88E3FF;

    AssemblyPanel(MEAssembly machine) {
        super(0, 0, machine instanceof MetaTileEntityMEInputAssembly ? 356 : 176, 198);
        this.machine = machine;
        this.input = machine instanceof MetaTileEntityMEInputAssembly;
    }

    @SideOnly(Side.CLIENT)
    static void label(String text, int x, int y, int width, int color, boolean center) {
        int length = Minecraft.getMinecraft().fontRenderer.getStringWidth(text);
        float scale = Math.min(1, (float)width / Math.max(1, length));
        drawStringSized(text, center ? x + (width - length * scale) / 2 : x, y, color, false, scale, false);
    }

    @SideOnly(Side.CLIENT)
    static void icon(IAEStack<?> value, int x, int y) {
        if (value instanceof IAEItemStack item) {
            ItemStack stack = item.createItemStack();
            stack.setCount(1);
            RenderUtil.drawItemStack(stack, x + 1, y + 1);
        } else if (value instanceof IAEFluidStack fluid) {
            RenderUtil.drawFluidForGui(fluid.getFluidStack(), (int)Math.min(Integer.MAX_VALUE, value.getStackSize()),
                x + 1, y + 1, 16, 16);
        }
    }

    @SideOnly(Side.CLIENT)
    static void tooltip(Widget widget, IAEStack<?> value, int mx, int my) {
        if (value == null) return;
        List<String> lines = new ArrayList<>();
        ItemStack stack = ItemStack.EMPTY;
        NBTTagCompound tag;
        if (value instanceof IAEItemStack item) {
            stack = item.createItemStack();
            lines.add(stack.getDisplayName());
            tag = stack.getTagCompound();
        } else {
            var fluid = ((IAEFluidStack)value).getFluidStack();
            lines.add(fluid.getLocalizedName());
            tag = fluid.tag;
        }
        lines.add(Long.toString(value.getStackSize()) + (value instanceof IAEFluidStack ? " mB" : ""));
        if (tag != null) lines.add(tag.toString());
        widget.drawHoveringText(stack, lines, -1, mx, my);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mx, int my, float partial, IRenderContext context) {
        int x = getPosition().x, y = getPosition().y;
        label(I18n.format(machine.getMetaFullName()), x + 8, y + 6, input ? 224 : 111, INK, false);
        int lamp = x + (input ? 252 : 125);
        boolean online = machine.isOnline();
        drawSolidRect(lamp, y + 6, 6, 6, online ? 0xff295538 : 0xff702424);
        drawSolidRect(lamp + 1, y + 7, 4, 4, online ? 0xff42de70 : 0xffff5345);
        label(I18n.format(online ? "ac.me.online" : "ac.me.offline"), lamp + 9, y + 5,
            input ? 84 : 36, online ? 0x16572e : 0x852828, false);
        label(I18n.format("container.inventory"), x + (input ? 97 : 7), y + 104, 150, INK, false);
        if (!input) return;
        for (int i = 0; i < 2; i++) {
            int start = x + AssemblyLayout.grid(i == 1);
            drawSolidRect(start - 2, y + 17, 160, 11, i == 0 ? 0xff855927 : 0xff275e7b);
            drawSolidRect(start - 2, y + 28, 160, 74, i == 0 ? 0xffd9cdb7 : 0xffb9cdd7);
            label(I18n.format(i == 0 ? "ac.me.item.config" : "ac.me.fluid.config"), start, y + 19, 72, 0xffffff, true);
            label(I18n.format(i == 0 ? "ac.me.item.stock" : "ac.me.fluid.stock"), start + 84, y + 19, 72, 0xffffff, true);
            label(">", start + 72, y + 61, 12, i == 0 ? 0x855927 : 0x275e7b, true);
        }
        drawSolidRect(x + 166, y + 17, 24, 85, 0xffadb1b8);
        label(I18n.format("ac.me.control"), x + 167, y + 19, 22, INK, true);
        drawSolidRect(x + 169, y + 33, 18, 18, machine.isWorkingEnabled() ? 0xff246749 : 0xff762828);
        label("AE", x + 169, y + 38, 18, 0xffffff, true);
        for (int offset : new int[]{8, 266}) {
            drawSolidRect(x + offset, y + 114, 82, 76, 0xff999999);
            drawSolidRect(x + offset + 1, y + 115, 80, 74, 0xffb5b5b5);
            drawSolidRect(x + offset + 3, y + 173, 76, 14, 0xff395266);
        }
        String[] keys = {"guide", "toggle", "extra", "circuit", "wheel", "status", "channel", "dual"};
        int[] heights = {118,132,146,160,176,118,160,176};
        for (int i = 0; i < keys.length; i++) {
            label(I18n.format("ac.me." + keys[i]), x + (i < 5 ? 12 : 270), y + heights[i], 74,
                heights[i] == 176 ? 0xffffff : INK, true);
        }
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseClicked(int x, int y, int button) {
        if (input && button == 0 && isMouseOver(getPosition().x + 169, getPosition().y + 33, 18, 18, x, y)) {
            writeClientAction(1, buf -> {});
            return true;
        }
        return false;
    }

    @Override public void handleClientAction(int id, net.minecraft.network.PacketBuffer buf) {
        if (input && id == 1 && machine.editable(gui.entityPlayer)) machine.setWorkingEnabled(!machine.isWorkingEnabled());
    }
}
