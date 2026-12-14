package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.*;
import appeng.fluids.util.AEFluidStack;
import appeng.util.item.AEItemStack;
import gregtech.api.gui.*;
import gregtech.api.gui.widgets.ScrollableListWidget;
import gregtech.api.util.Position;
import gregtech.client.utils.RenderUtil;
import gregtech.common.gui.widget.appeng.AEFluidGridWidget;
import gregtech.common.gui.widget.appeng.AEItemGridWidget;
import gregtech.common.gui.widget.appeng.slot.AEFluidDisplayWidget;
import gregtech.common.gui.widget.appeng.slot.AEItemDisplayWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

import static github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyLayout.*;

final class OutputColumn extends ScrollableListWidget {
    private final OutputBuffer buffer;
    private final boolean fluid;
    private final IAEStack<?>[] visible = new IAEStack<?>[ROWS];
    private final Widget[] cells = new Widget[ROWS];
    private int offset, count;
    private NBTTagCompound sent;

    OutputColumn(OutputBuffer buffer, boolean fluid) {
        super(column(fluid), 52, COLUMN, ROWS * 18);
        this.buffer = buffer;
        this.fluid = fluid;
        if (fluid) {
            FluidSource source = new FluidSource(this, buffer.fluids);
            for (int i = 0; i < ROWS; i++) {
                FluidRowCell cell = new FluidRowCell(source, i);
                cells[i] = cell;
                addWidget(cell);
            }
        } else {
            ItemSource source = new ItemSource(this, buffer.items);
            for (int i = 0; i < ROWS; i++) {
                ItemRowCell cell = new ItemRowCell(source, i);
                cells[i] = cell;
                addWidget(cell);
            }
        }
        slotHeight = 18;
        syncScroll();
    }

    int offset() { return offset; }

    private IAEStack<?> record(int row) {
        return row >= 0 && row < ROWS ? visible[row] : null;
    }

    private void layoutRows() {
        Position position = getPosition();
        for (int i = 0; i < widgets.size(); i++) {
            widgets.get(i).setParentPosition(new Position(position.x, position.y + i * 18));
        }
    }

    private void syncScroll() {
        slotHeight = 18;
        totalListHeight = Math.max(ROWS, count) * 18;
        scrollOffset = offset * 18;
        layoutRows();
    }

    @Override protected boolean recomputeSize() {
        layoutRows();
        return false;
    }

    @Override protected void onPositionUpdate() {
        layoutRows();
    }

    @Override public void initWidget() {
        super.initWidget();
        layoutRows();
    }

    @Override public void handleClientAction(int id, PacketBuffer buf) {
        if (id != 1) return;
        try {
            offset = clamp(buf.readVarInt(), count);
        } catch (RuntimeException ignored) {
            return;
        }
        syncScroll();
    }

    private boolean onScrollBar(int mouseX, int mouseY) {
        Position position = getPosition();
        return isMouseOver(position.x + getSize().width - 10, position.y, 10, getSize().height, mouseX, mouseY);
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseWheelMove(int mouseX, int mouseY, int delta) {
        if (delta == 0 || !isMouseOverElement(mouseX, mouseY)) return false;
        int next = clamp(offset - Integer.signum(delta), count);
        if (next != offset) {
            offset = next;
            syncScroll();
            writeClientAction(1, buf -> buf.writeVarInt(offset));
        }
        return true;
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseClicked(int mouseX, int mouseY, int button) {
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        if (onScrollBar(mouseX, mouseY)) {
            draggedOnScrollBar = true;
            dragTo(mouseY);
            return true;
        }
        draggedOnScrollBar = false;
        return isMouseOverElement(mouseX, mouseY);
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseDragged(int mouseX, int mouseY, int button, long timeDragged) {
        if (!draggedOnScrollBar) return false;
        lastMouseX = mouseX;
        lastMouseY = mouseY;
        dragTo(mouseY);
        return true;
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseReleased(int mouseX, int mouseY, int button) {
        draggedOnScrollBar = false;
        return false;
    }

    @SideOnly(Side.CLIENT)
    private void dragTo(int mouseY) {
        int maxRows = Math.max(0, count - ROWS);
        if (maxRows == 0) return;
        int trackTop = getPosition().y + 1;
        int travel = Math.max(1, getSize().height - 2 - 14);
        float fraction = (mouseY - trackTop - 7F) / travel;
        int next = clamp(Math.round(fraction * maxRows), count);
        if (next != offset) {
            offset = next;
            syncScroll();
            writeClientAction(1, buf -> buf.writeVarInt(offset));
        }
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
        syncScroll();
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
            syncScroll();
        } catch (IOException e) {
            throw new IllegalArgumentException("Bad ME page", e);
        }
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
        int x = getPosition().x, y = getPosition().y;
        int color = fluid ? AssemblyPanel.BLUE : AssemblyPanel.GOLD;
        GlStateManager.color(1F, 1F, 1F, 1F);
        drawSolidRect(x, y - 13, COLUMN, 13, fluid ? 0xff275e7b : 0xff855927);
        AssemblyPanel.label(I18n.format(fluid ? "ac.me.fluids" : "ac.me.items"), x + 3, y - 11, 32, 0xffffff, false);
        String types = I18n.format("ac.me.types", AssemblyLayout.count(count));
        int width = Math.min(50, Minecraft.getMinecraft().fontRenderer.getStringWidth(types));
        AssemblyPanel.label(types, x + COLUMN - 4 - width, y - 11, width, color, false);
        GlStateManager.color(1F, 1F, 1F, 1F);
        super.drawInBackground(mouseX, mouseY, partialTicks, context);
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    private static final class ItemSource extends AEItemGridWidget {
        private final OutputColumn column;

        ItemSource(OutputColumn column, IItemList<IAEItemStack> list) {
            super(0, 0, ROWS, list);
            this.column = column;
        }

        @Override public IAEItemStack getAt(int index) {
            IAEStack<?> value = column.record(index);
            return value instanceof IAEItemStack item ? item : null;
        }
    }

    private static final class FluidSource extends AEFluidGridWidget {
        private final OutputColumn column;

        FluidSource(OutputColumn column, IItemList<IAEFluidStack> list) {
            super(0, 0, ROWS, list);
            this.column = column;
        }

        @Override public IAEFluidStack getAt(int index) {
            IAEStack<?> value = column.record(index);
            return value instanceof IAEFluidStack fluid ? fluid : null;
        }
    }

    // Reuse GT's AEItemDisplayWidget tooltip/selection behavior, adjusting only the row
    // layout to the approved V6 column geometry.
    private static final class ItemRowCell extends AEItemDisplayWidget {
        private final ItemSource source;
        private final int index;

        ItemRowCell(ItemSource source, int index) {
            super(0, 0, source, index);
            this.source = source;
            this.index = index;
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
            Position pos = getPosition();
            int x = pos.x, y = pos.y;
            GlStateManager.color(1F, 1F, 1F, 1F);
            GuiTextures.SLOT.draw(x, y, 18, 18);
            GlStateManager.color(1F, 1F, 1F, 1F);
            GuiTextures.NUMBER_BACKGROUND.draw(x + 18, y, 50, 18);
            GlStateManager.color(1F, 1F, 1F, 1F);
            int stackX = x + 1, stackY = y + 1;
            IAEItemStack item = source.getAt(index);
            if (item != null) {
                ItemStack stack = item.createItemStack();
                stack.setCount(1);
                RenderUtil.drawItemStack(stack, stackX, stackY);
                GlStateManager.color(1F, 1F, 1F, 1F);
                drawStringSized(AssemblyLayout.quantity(item.getStackSize(), false), x + 22, y + 5,
                    AssemblyPanel.GOLD, false, 1F, false);
                GlStateManager.color(1F, 1F, 1F, 1F);
            }
            if (isMouseOverElement(mouseX, mouseY)) drawSelectionOverlay(stackX, stackY, 16, 16);
            GlStateManager.color(1F, 1F, 1F, 1F);
        }
    }

    private static final class FluidRowCell extends AEFluidDisplayWidget {
        private final FluidSource source;
        private final int index;

        FluidRowCell(FluidSource source, int index) {
            super(0, 0, source, index);
            this.source = source;
            this.index = index;
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
            Position pos = getPosition();
            int x = pos.x, y = pos.y;
            GlStateManager.color(1F, 1F, 1F, 1F);
            GuiTextures.FLUID_SLOT.draw(x, y, 18, 18);
            GlStateManager.color(1F, 1F, 1F, 1F);
            GuiTextures.NUMBER_BACKGROUND.draw(x + 18, y, 50, 18);
            GlStateManager.color(1F, 1F, 1F, 1F);
            int stackX = x + 1, stackY = y + 1;
            IAEFluidStack fluid = source.getAt(index);
            if (fluid != null) {
                RenderUtil.drawFluidForGui(fluid.getFluidStack(),
                    (int)Math.min(Integer.MAX_VALUE, fluid.getStackSize()), stackX, stackY, 16, 16);
                GlStateManager.color(1F, 1F, 1F, 1F);
                drawStringSized(AssemblyLayout.quantity(fluid.getStackSize(), true), x + 22, y + 5,
                    AssemblyPanel.BLUE, false, 1F, false);
                GlStateManager.color(1F, 1F, 1F, 1F);
            }
            if (isMouseOverElement(mouseX, mouseY)) drawSelectionOverlay(stackX, stackY, 16, 16);
            GlStateManager.color(1F, 1F, 1F, 1F);
        }
    }
}
