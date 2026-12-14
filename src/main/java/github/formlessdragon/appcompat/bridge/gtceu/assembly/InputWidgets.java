package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.data.*;
import gregtech.api.capability.GregtechDataCodes;
import gregtech.api.gui.*;
import gregtech.api.gui.widgets.AbstractWidgetGroup;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import gregtech.api.util.TextFormattingUtil;
import gregtech.client.utils.RenderUtil;
import gregtech.common.gui.widget.appeng.*;
import gregtech.common.gui.widget.appeng.slot.*;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.IConfigurableSlot;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.io.IOException;

import static github.formlessdragon.appcompat.bridge.gtceu.assembly.AssemblyLayout.*;
import static github.formlessdragon.appcompat.bridge.gtceu.assembly.InputBuffer.SIZE;

// Keep GT's HEI targets, wheel and AmountSetSlot, but separate their input handling
// from the original 90px stock offset and lossy fluid-name-only wire format.
final class InputWidgets extends AbstractWidgetGroup {
    private static final int ITEM_MASK = 0xff948978;
    private static final int FLUID_MASK = 0xff3e5f75;
    private final Items items;
    private final Fluids fluids;

    InputWidgets(MetaTileEntityMEInputAssembly machine) {
        super(new Position(0, 0), new Size(INPUT_WIDTH, INPUT_HEIGHT));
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
            GlStateManager.color(1F, 1F, 1F, 1F);
            popup.drawInBackground(x, y, partial, context);
            popup.getText().drawInBackground(x, y, partial, context);
            GlStateManager.color(1F, 1F, 1F, 1F);
        }
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInForeground(int x, int y) {
        if (!items.popup().isVisible() && !fluids.popup().isVisible()) super.drawInForeground(x, y);
    }

    private static final int SNAPSHOT = 27;

    private static void place(AEConfigWidget<?> group, AmountSetSlot<?> amount, boolean fluid) {
        group.setSize(new Size(156, 72));
        amount.setSelfPosition(new Position(138 - grid(fluid), 84 - MATRIX_Y));
        amount.getText().setSelfPosition(new Position(141 - grid(fluid), 98 - MATRIX_Y));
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
    private static void white() {
        GlStateManager.color(1F, 1F, 1F, 1F);
    }

    // Reuse GT's AEItemConfigSlot rendering/interaction, changing only the stock offset (84)
    // and the half-panel backing mask.
    private static final class ItemCell extends AEItemConfigSlot {
        ItemCell(AEItemConfigWidget parent, int index) {
            super(index % 4 * 18, index / 4 * 18, parent, index);
        }

        @Override protected boolean mouseOverStock(int mouseX, int mouseY) {
            Position pos = getPosition();
            return isMouseOver(pos.x + STOCK, pos.y, 18, 18, mouseX, mouseY);
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
            Position pos = getPosition();
            IConfigurableSlot<IAEItemStack> slot = getParentWidget().getDisplay(index);
            IAEItemStack config = slot.getConfig();
            IAEItemStack stock = slot.getStock();
            white();
            GuiTextures.SLOT.draw(pos.x, pos.y, 18, 18);
            white();
            Widget.drawSolidRect(pos.x + 1, pos.y + 1, 16, 16, ITEM_MASK);
            white();
            GuiTextures.CONFIG_ARROW_DARK.draw(pos.x, pos.y, 18, 18);
            if (select) {
                white();
                GuiTextures.SELECT_BOX.draw(pos.x, pos.y, 18, 18);
            }
            white();
            GuiTextures.SLOT.draw(pos.x + STOCK, pos.y, 18, 18);
            white();
            Widget.drawSolidRect(pos.x + STOCK + 1, pos.y + 1, 16, 16, ITEM_MASK);
            int stackX = pos.x + 1;
            int stackY = pos.y + 1;
            if (config != null) {
                ItemStack stack = config.createItemStack();
                stack.setCount(1);
                white();
                RenderUtil.drawItemStack(stack, stackX, stackY);
                white();
                String amountStr = TextFormattingUtil.formatLongToCompactString(config.getStackSize(), 4);
                drawStringFixedCorner(amountStr, stackX + 17, stackY + 17, 0xffffff, true, 0.5F);
                white();
            }
            if (stock != null) {
                ItemStack stack = stock.createItemStack();
                stack.setCount(1);
                white();
                RenderUtil.drawItemStack(stack, stackX + STOCK, stackY);
                white();
                String amountStr = TextFormattingUtil.formatLongToCompactString(stock.getStackSize(), 4);
                drawStringFixedCorner(amountStr, stackX + STOCK + 17, stackY + 17, 0xffffff, true, 0.5F);
                white();
            }
            if (mouseOverConfig(mouseX, mouseY)) {
                drawSelectionOverlay(stackX, stackY, 16, 16);
            } else if (mouseOverStock(mouseX, mouseY)) {
                drawSelectionOverlay(stackX + STOCK, stackY, 16, 16);
            }
            white();
        }
    }

    // Keeps the legacy NBT fluid-cell action while reusing GT's AEFluidConfigSlot
    // drawing, tooltip, wheel, HEI target and empty-slot hover text.
    private static final class FluidCell extends AEFluidConfigSlot {
        FluidCell(AEFluidConfigWidget parent, int index) {
            super(index % 4 * 18, index / 4 * 18, parent, index);
        }

        @Override protected boolean mouseOverStock(int mouseX, int mouseY) {
            Position pos = getPosition();
            return isMouseOver(pos.x + STOCK, pos.y, 18, 18, mouseX, mouseY);
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
            Position pos = getPosition();
            IConfigurableSlot<IAEFluidStack> slot = getParentWidget().getDisplay(index);
            IAEFluidStack config = slot.getConfig();
            IAEFluidStack stock = slot.getStock();
            white();
            GuiTextures.FLUID_SLOT.draw(pos.x, pos.y, 18, 18);
            white();
            Widget.drawSolidRect(pos.x + 1, pos.y + 1, 16, 16, FLUID_MASK);
            white();
            GuiTextures.CONFIG_ARROW.draw(pos.x, pos.y, 18, 18);
            if (select) {
                white();
                GuiTextures.SELECT_BOX.draw(pos.x, pos.y, 18, 18);
            }
            white();
            GuiTextures.FLUID_SLOT.draw(pos.x + STOCK, pos.y, 18, 18);
            white();
            Widget.drawSolidRect(pos.x + STOCK + 1, pos.y + 1, 16, 16, FLUID_MASK);
            int stackX = pos.x + 1;
            int stackY = pos.y + 1;
            if (config != null) {
                white();
                RenderUtil.drawFluidForGui(config.getFluidStack(), config.getFluidStack().amount, stackX, stackY, 16, 16);
                white();
                String amountStr = TextFormattingUtil.formatLongToCompactString(config.getStackSize(), 4) + "L";
                drawStringFixedCorner(amountStr, stackX + 17, stackY + 17, 0xffffff, true, 0.5F);
                white();
            }
            if (stock != null) {
                white();
                RenderUtil.drawFluidForGui(stock.getFluidStack(), stock.getFluidStack().amount, stackX + STOCK, stackY, 16, 16);
                white();
                String amountStr = TextFormattingUtil.formatLongToCompactString(stock.getStackSize(), 4) + "L";
                drawStringFixedCorner(amountStr, stackX + STOCK + 17, stackY + 17, 0xffffff, true, 0.5F);
                white();
            }
            if (mouseOverConfig(mouseX, mouseY)) {
                drawSelectionOverlay(stackX, stackY, 16, 16);
            } else if (mouseOverStock(mouseX, mouseY)) {
                drawSelectionOverlay(stackX + STOCK, stackY, 16, 16);
            }
            white();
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
            super(grid(false), MATRIX_Y, machine.items);
            this.machine = machine;
            clearAllWidgets();
            for (int i = 0; i < SIZE; i++) addWidget(new ItemCell(this, i));
            addWidget(amountSetWidget);
            addWidget(amountSetWidget.getText());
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

        AmountSetSlot<?> popup() { return amountSetWidget; }
    }

    static final class Fluids extends AEFluidConfigWidget {
        private final MetaTileEntityMEInputAssembly machine;
        private NBTTagCompound sent;

        Fluids(MetaTileEntityMEInputAssembly machine) {
            super(grid(true), MATRIX_Y, machine.fluids);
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

        AmountSetSlot<?> popup() { return amountSetWidget; }
    }
}
