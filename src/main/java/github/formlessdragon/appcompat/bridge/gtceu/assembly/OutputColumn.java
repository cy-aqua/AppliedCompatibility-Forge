package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.*;
import appeng.util.item.AEItemStack;
import appeng.fluids.util.AEFluidStack;
import gregtech.api.gui.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

import static github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyLayout.*;

final class OutputColumn extends Widget {
    private final OutputBuffer buffer;
    private final boolean fluid;
    private final IAEStack<?>[] visible = new IAEStack<?>[ROWS];
    private int offset, count;
    private NBTTagCompound sent;

    OutputColumn(OutputBuffer buffer, boolean fluid) {
        super(column(fluid), 31, COLUMN, 72);
        this.buffer = buffer;
        this.fluid = fluid;
    }

    int offset() { return offset; }

    @Override public void handleClientAction(int id, PacketBuffer buf) {
        if (id == 1) offset = clamp(buf.readVarInt(), count);
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseWheelMove(int x, int y, int delta) {
        if (delta == 0 || !isMouseOverElement(x, y)) return false;
        offset = clamp(offset - Integer.signum(delta), count);
        writeClientAction(1, buf -> buf.writeVarInt(offset));
        return true;
    }

    // Per-viewer window. No list-size-dependent packets, including on first open.
    @Override public void detectAndSendChanges() {
        Iterable<? extends IAEStack<?>> records = fluid ? buffer.fluids : buffer.items;
        int total = 0;
        for (var entry : records) total++;
        count = total;
        offset = clamp(offset, count);
        NBTTagCompound next = new NBTTagCompound();
        next.setInteger("count", count);
        next.setInteger("offset", offset);
        int index = 0;
        for (var entry : records) {
            if (index++ < offset) continue;
            NBTTagCompound tag = new NBTTagCompound();
            entry.writeToNBT(tag);
            next.setTag(Integer.toString(index - offset - 1), tag);
            if (index - offset == ROWS) break;
        }
        if (!next.equals(sent)) {
            sent = next;
            writeUpdateInfo(1, buf -> buf.writeCompoundTag(next));
        }
    }

    @Override public void readUpdateInfo(int id, PacketBuffer buf) {
        if (id != 1) return;
        try {
            NBTTagCompound page = buf.readCompoundTag();
            if (page == null) return;
            count = page.getInteger("count");
            offset = clamp(page.getInteger("offset"), count);
            for (int i = 0; i < ROWS; i++) {
                String key = Integer.toString(i);
                NBTTagCompound tag = page.getCompoundTag(key);
                visible[i] = !page.hasKey(key) ? null : fluid ? AEFluidStack.fromNBT(tag) : AEItemStack.fromNBT(tag);
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("Bad ME page", e);
        }
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mx, int my, float partial, IRenderContext context) {
        int x = getPosition().x, y = getPosition().y;
        int color = fluid ? AssemblyPanel.BLUE : AssemblyPanel.GOLD;
        var font = Minecraft.getMinecraft().fontRenderer;
        drawSolidRect(x, y - 13, COLUMN, 13, fluid ? 0xff275e7b : 0xff855927);
        AssemblyPanel.label(I18n.format(fluid ? "ac.me.fluids" : "ac.me.items"), x + 3, y - 11, 32, 0xffffff, false);
        String types = I18n.format("ac.me.types", amount(count, false, 28, font::getStringWidth));
        AssemblyPanel.label(types, x + 74 - Math.min(38, font.getStringWidth(types)), y - 11, 38, color, false);
        for (int i = 0; i < ROWS; i++) {
            int top = y + i * 18;
            GuiTextures.SLOT_DARK.draw(x, top, 18, 18);
            GuiTextures.NUMBER_BACKGROUND.draw(x + 18, top, 50, 18);
            drawSolidRect(x + 19, top + 1, 48, 16, 0x87111724);
            if (visible[i] == null) continue;
            AssemblyPanel.icon(visible[i], x, top);
            String text = amount(visible[i].getStackSize(), fluid, 42, font::getStringWidth);
            AssemblyPanel.label(text, x + 64 - Math.min(42, font.getStringWidth(text)), top + 5, 42, color, false);
        }
        GuiTextures.NUMBER_BACKGROUND.draw(x + 68, y, 10, 72);
        int height = thumb(count);
        int top = y + 1 + (int)((long)(70 - height) * offset / Math.max(1, count - ROWS));
        drawSolidRect(x + 69, top, 8, height, 0xffbbc1c8);
        for (int i = -2; i <= 2; i += 2) drawSolidRect(x + 71, top + height / 2 + i, 4, 1, 0xff515863);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInForeground(int mx, int my) {
        if (isMouseOverElement(mx, my) && mx < getPosition().x + 68) {
            int row = (my - getPosition().y) / 18;
            if (row >= 0 && row < ROWS) AssemblyPanel.tooltip(this, visible[row], mx, my);
        }
    }
}
