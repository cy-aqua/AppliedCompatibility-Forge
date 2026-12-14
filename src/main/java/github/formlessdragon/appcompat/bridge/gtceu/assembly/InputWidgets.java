package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.*;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.gui.*;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import gregtech.common.gui.widget.appeng.*;
import gregtech.common.gui.widget.appeng.slot.*;
import gregtech.api.gui.widgets.AbstractWidgetGroup;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

import static github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyLayout.*;
import static github.formlessdragon.appcompat.bridge.gtceu.assembly.InputBuffer.SIZE;

// Keep GT's HEI targets, wheel and AmountSetSlot, but separate their input handling
// from the original 90px stock offset and lossy fluid-name-only wire format.
final class InputWidgets extends AbstractWidgetGroup {
    private final Items items;
    private final Fluids fluids;

    InputWidgets(MetaTileEntityMEInputAssembly machine) {
        super(new Position(0, 0), new Size(356, 198));
        addWidget(items = new Items(machine));
        addWidget(fluids = new Fluids(machine));
    }

    @Override public void handleClientAction(int id, PacketBuffer buf) {
        if (id != 1) return;
        int start = buf.readerIndex();
        int group = buf.readVarInt();
        buf.readerIndex(start);
        if (group == 0 || group == 1) super.handleClientAction(id, buf);
    }

    @Override @SideOnly(Side.CLIENT)
    public boolean mouseClicked(int x, int y, int button) {
        var popup = items.popup().isVisible() ? items.popup() : fluids.popup();
        if (popup.isVisible() && popup.isMouseOverElement(x, y)) {
            popup.getText().mouseClicked(x, y, button);
            return true;
        }
        if (items.popup().isVisible()) items.disableAmount();
        if (fluids.popup().isVisible()) fluids.disableAmount();
        return super.mouseClicked(x, y, button);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int x, int y, float partial, IRenderContext context) {
        super.drawInBackground(x, y, partial, context);
        var popup = items.popup().isVisible() ? items.popup() : fluids.popup();
        if (popup.isVisible()) {
            popup.drawInBackground(x, y, partial, context);
            popup.getText().drawInBackground(x, y, partial, context);
        }
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInForeground(int x, int y) {
        if (!items.popup().isVisible() && !fluids.popup().isVisible()) super.drawInForeground(x, y);
    }

    private static final int SNAPSHOT = 27;

    private static void place(AEConfigWidget<?> group, AmountSetSlot<?> amount, boolean fluid) {
        group.setSize(new Size(156, 72));
        amount.setSelfPosition(new Position(138 - grid(fluid), 55));
        amount.getText().setSelfPosition(new Position(141 - grid(fluid), 69));
    }

    private static boolean allowed(PacketBuffer buf, int id, boolean fluid) {
        if (id != 1) return false;
        int start = buf.readerIndex();
        try {
            int index = buf.readVarInt(), action = buf.readVarInt();
            if (index < 0 || index > SIZE + 1) return false;
            if (index == SIZE) {
                if (action == 0) {
                    int selected = buf.readVarInt();
                    return selected >= -1 && selected < SIZE;
                }
                long amount = buf.readVarLong();
                return action == 1 && amount > 0 && amount <= Integer.MAX_VALUE;
            }
            if (index == SIZE + 1) return true;
            if (action == 1002) return buf.readInt() > 0;
            return action == 1000 || action == (fluid ? GregtechDataCodes.LOAD_PHANTOM_FLUID_STACK_FROM_NBT : 1001);
        } finally {
            buf.readerIndex(start);
        }
    }

    private static NBTTagCompound snapshot(AEConfigWidget<?> group) {
        for (Widget child : group.widgets) if (child.isActive()) child.detectAndSendChanges();
        NBTTagCompound result = new NBTTagCompound();
        for (int i = 0; i < SIZE; i++) {
            var slot = group.getConfig(i);
            result.setTag("c" + i, InputBuffer.encode(slot.getConfig()));
            result.setTag("s" + i, InputBuffer.encode(slot.getStock()));
        }
        return result;
    }

    private static NBTTagCompound read(PacketBuffer buf) {
        try {
            return buf.readCompoundTag();
        } catch (IOException e) {
            throw new IllegalArgumentException("Bad ME config", e);
        }
    }

    @SideOnly(Side.CLIENT)
    private static void draw(AEConfigWidget<?> group, boolean fluid, int mx, int my) {
        int x = group.getPosition().x, y = group.getPosition().y;
        int configured = 0;
        for (int i = 0; i < SIZE; i++) {
            var slot = group.getDisplay(i);
            if (slot.getConfig() != null) configured++;
            for (int side = 0; side < 2; side++) {
                int left = x + i % 4 * 18 + side * STOCK, top = y + i / 4 * 18;
                GuiTextures.SLOT.draw(left, top, 18, 18);
                if (side == 1) Widget.drawSolidRect(left + 1, top + 1, 16, 16, fluid ? 0xff798996 : 0xff948978);
                IAEStack<?> value = side == 0 ? slot.getConfig() : slot.getStock();
                if (value != null) {
                    AssemblyPanel.icon(value, left, top);
                    String text = amount(value.getStackSize(), fluid, 32, Minecraft.getMinecraft().fontRenderer::getStringWidth);
                    Widget.drawStringFixedCorner(text, left + 18, top + 18, 0xffffff, true, 0.5f);
                }
                if (Widget.isMouseOver(left, top, 18, 18, mx, my))
                    Widget.drawSolidRect(left + 1, top + 1, 16, 16, 0x55ffffff);
            }
        }
        String label = I18n.format(fluid ? "ac.me.fluids" : "ac.me.items") + "   " + configured + " / 16";
        AssemblyPanel.label(label, x - grid(fluid) + 270, y + (fluid ? 117 : 103), 74, AssemblyPanel.INK, true);
    }

    @SideOnly(Side.CLIENT)
    private static void hover(AEConfigWidget<?> group, AmountSetSlot<?> popup, int mx, int my) {
        int dx = mx - group.getPosition().x, dy = my - group.getPosition().y;
        boolean stock = dx >= STOCK;
        if (stock) dx -= STOCK;
        if (dx >= 0 && dx < 72 && dy >= 0 && dy < 72 && !popup.isVisible()) {
            var slot = group.getDisplay(dy / 18 * 4 + dx / 18);
            AssemblyPanel.tooltip(group, stock ? slot.getStock() : slot.getConfig(), mx, my);
        }
    }

    private static final class FluidCell extends AEFluidConfigSlot {
        FluidCell(AEFluidConfigWidget parent, int index) {
            super(index % 4 * 18, index / 4 * 18, parent, index);
        }

        @Override public void handleClientAction(int action, PacketBuffer packet) {
            if (action == GregtechDataCodes.LOAD_PHANTOM_FLUID_STACK_FROM_NBT) {
                var tag = read(packet);
                if (tag != null) {
                    var stack = InputBuffer.fluid(tag);
                    if (stack != null) parentWidget.getConfig(index).setConfig(stack);
                }
                return;
            }
            super.handleClientAction(action, packet);
        }

        @Override @SideOnly(Side.CLIENT)
        public boolean mouseClicked(int x, int y, int button) {
            if (button == 0 && mouseOverConfig(x, y)) {
                var fluid = FluidUtil.getFluidContained(gui.entityPlayer.inventory.getItemStack());
                if (fluid != null) {
                    writeClientAction(GregtechDataCodes.LOAD_PHANTOM_FLUID_STACK_FROM_NBT,
                        buf -> buf.writeCompoundTag(fluid.writeToNBT(new NBTTagCompound())));
                    parentWidget.enableAmount(index);
                    return true;
                }
            }
            return super.mouseClicked(x, y, button);
        }
    }

    static final class Items extends AEItemConfigWidget {
        private final MetaTileEntityMEInputAssembly machine;
        private NBTTagCompound sent;

        Items(MetaTileEntityMEInputAssembly machine) {
            super(grid(false), 29, machine.items);
            this.machine = machine;
            place(this, amountSetWidget, false);
        }

        @Override public void handleClientAction(int id, PacketBuffer buf) {
            if (!machine.editable(gui.entityPlayer) || !allowed(buf, id, false)) return;
            super.handleClientAction(id, buf);
            machine.markDirty();
        }

        @Override public void detectAndSendChanges() {
            NBTTagCompound next = snapshot(this);
            if (!next.equals(sent)) {
                sent = next;
                writeUpdateInfo(SNAPSHOT, buf -> buf.writeCompoundTag(next));
            }
        }

        @Override public void readUpdateInfo(int id, PacketBuffer buf) {
            if (id != SNAPSHOT) {
                super.readUpdateInfo(id, buf);
                return;
            }
            var tag = read(buf);
            for (int i = 0; i < SIZE; i++) {
                var slot = getDisplay(i);
                slot.setConfig(InputBuffer.item(tag.getCompoundTag("c" + i)));
                slot.setStock(InputBuffer.item(tag.getCompoundTag("s" + i)));
            }
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mx, int my, float partial, IRenderContext context) {
            draw(this, false, mx, my);
        }

        AmountSetSlot<?> popup() { return amountSetWidget; }

        @Override @SideOnly(Side.CLIENT)
        public void drawInForeground(int mx, int my) {
            hover(this, amountSetWidget, mx, my);
        }
    }

    static final class Fluids extends AEFluidConfigWidget {
        private final MetaTileEntityMEInputAssembly machine;
        private NBTTagCompound sent;

        Fluids(MetaTileEntityMEInputAssembly machine) {
            super(grid(true), 29, machine.fluids);
            this.machine = machine;
            clearAllWidgets();
            for (int i = 0; i < SIZE; i++) addWidget(new FluidCell(this, i));
            addWidget(amountSetWidget);
            addWidget(amountSetWidget.getText());
            place(this, amountSetWidget, true);
        }

        @Override public void handleClientAction(int id, PacketBuffer buf) {
            if (!machine.editable(gui.entityPlayer) || !allowed(buf, id, true)) return;
            super.handleClientAction(id, buf);
            machine.markDirty();
        }

        @Override public void detectAndSendChanges() {
            NBTTagCompound next = snapshot(this);
            if (!next.equals(sent)) {
                sent = next;
                writeUpdateInfo(SNAPSHOT, buf -> buf.writeCompoundTag(next));
            }
        }

        @Override public void readUpdateInfo(int id, PacketBuffer buf) {
            if (id != SNAPSHOT) {
                super.readUpdateInfo(id, buf);
                return;
            }
            var tag = read(buf);
            for (int i = 0; i < SIZE; i++) {
                var slot = getDisplay(i);
                slot.setConfig(InputBuffer.fluid(tag.getCompoundTag("c" + i)));
                slot.setStock(InputBuffer.fluid(tag.getCompoundTag("s" + i)));
            }
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mx, int my, float partial, IRenderContext context) {
            draw(this, true, mx, my);
        }

        AmountSetSlot<?> popup() { return amountSetWidget; }

        @Override @SideOnly(Side.CLIENT)
        public void drawInForeground(int mx, int my) {
            hover(this, amountSetWidget, mx, my);
        }
    }
}
