package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.api.gui.GuiTextures;
import gregtech.api.gui.IRenderContext;
import gregtech.api.gui.Widget;
import gregtech.api.gui.resources.TextureArea;
import gregtech.api.gui.widgets.AbstractWidgetGroup;
import gregtech.api.gui.widgets.ClickButtonWidget;
import gregtech.api.util.LocalizationUtils;
import gregtech.api.util.Position;
import gregtech.api.util.Size;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.ArrayList;
import java.util.List;

final class InputButtons extends AbstractWidgetGroup {
    InputButtons(MetaTileEntityMEInputAssembly machine) {
        super(new Position(0, 0), new Size(AssemblyLayout.INPUT_WIDTH, AssemblyLayout.INPUT_HEIGHT));
        for (boolean fluid : new boolean[]{false, true}) {
            int offset = fluid ? 256 : 0;
            addWidget(new ActionButton(machine, fluid, 27 + offset, 126, 18, 18,
                ActionButton.Style.CLEAR, InputBatchOps.Operation.CLEAR, 0));
            addWidget(new ActionButton(machine, fluid, 55 + offset, 126, 18, 18,
                ActionButton.Style.INITIAL, InputBatchOps.Operation.INITIAL, 0));
            int[] scaleX = {12, 32, 52, 72};
            for (int i = 0; i < InputBatchOps.FACTORS.length; i++) {
                addWidget(new ActionButton(machine, fluid, scaleX[i] + offset, 152, 16, 16,
                    ActionButton.Style.SCALE, InputBatchOps.Operation.MULTIPLY, InputBatchOps.FACTORS[i]));
            }
            int[] addX = {8, 23, 42, 66};
            int[] addWidth = {13, 17, 22, 26};
            for (int i = 0; i < InputBatchOps.DELTAS.length; i++) {
                addWidget(new ActionButton(machine, fluid, addX[i] + offset, 176, addWidth[i], 14,
                    ActionButton.Style.DELTA, InputBatchOps.Operation.ADD, InputBatchOps.DELTAS[i]));
            }
        }
    }

    @Override public void handleClientAction(int id, PacketBuffer buffer) {
        if (id != 1 || widgets.isEmpty()) return;
        int index, update;
        try {
            index = buffer.readVarInt();
            update = buffer.readVarInt();
        } catch (RuntimeException ignored) {
            return;
        }
        if (index < 0 || index >= widgets.size() || update != 1) return;
        Widget widget = widgets.get(index);
        if (!(widget instanceof ActionButton button)) return;
        button.handleClientAction(update, buffer);
    }

    static final class ActionButton extends ClickButtonWidget {
        enum Style { CLEAR, INITIAL, SCALE, DELTA }

        private static final TextureArea RESET_ITEM = resetIcon("item");
        private static final TextureArea RESET_FLUID = resetIcon("fluid");

        private static TextureArea resetIcon(String type) {
            return new TextureArea(new ResourceLocation("appcompat", "textures/gui/reset_" + type + ".png"), 0, 0, 1, 1);
        }

        private final MetaTileEntityMEInputAssembly machine;
        private final boolean fluid;
        private final Style style;
        private final InputBatchOps.Operation operation;
        private final int amount;

        ActionButton(MetaTileEntityMEInputAssembly machine, boolean fluid, int x, int y, int width, int height,
                     Style style, InputBatchOps.Operation operation, int amount) {
            super(x, y, width, height, "", data -> {});
            this.machine = machine;
            this.fluid = fluid;
            this.style = style;
            this.operation = operation;
            this.amount = amount;
        }

        @Override @SideOnly(Side.CLIENT)
        public boolean mouseClicked(int mouseX, int mouseY, int button) {
            if (button != 0 || !isVisible() || !isActive() || !isMouseOverElement(mouseX, mouseY)) return false;
            triggerButton();
            return true;
        }

        @Override @SideOnly(Side.CLIENT)
        protected void triggerButton() {
            Widget.ClickData clickData = new Widget.ClickData(0, isShiftDown(), isCtrlDown());
            writeClientAction(1, clickData::writeToBuf);
            playButtonClickSound();
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
            Position pos = getPosition();
            Size size = getSize();
            int x = pos.x, y = pos.y, w = size.width, h = size.height;
            if (style == Style.CLEAR || style == Style.INITIAL) {
                GlStateManager.color(1F, 1F, 1F, 1F);
                GuiTextures.BUTTON.draw(x, y, 18, 18);
                GlStateManager.color(1F, 1F, 1F, 1F);
                if (style == Style.CLEAR) {
                    (fluid ? GuiTextures.BUTTON_FLUID_VOID : GuiTextures.BUTTON_ITEM_VOID).draw(x, y, 18, 18);
                } else {
                    GlStateManager.enableTexture2D();
                    GlStateManager.enableBlend();
                    GlStateManager.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
                    (fluid ? RESET_FLUID : RESET_ITEM).draw(x, y, w, h);
                    GlStateManager.disableBlend();
                }
                GlStateManager.color(1F, 1F, 1F, 1F);
                return;
            }
            if (style == Style.SCALE) {
                Widget.drawSolidRect(x, y, w, h, 0xff8b8b8b);
                Widget.drawSolidRect(x, y, w - 1, 1, 0xffffffff);
                Widget.drawSolidRect(x, y, 1, h - 1, 0xffffffff);
                Widget.drawSolidRect(x + w - 1, y + 1, 1, h - 1, 0xff373737);
                Widget.drawSolidRect(x + 1, y + h - 1, w - 1, 1, 0xff373737);
                GlStateManager.color(1F, 1F, 1F, 1F);
                String text = (isShiftDown() ? "/" : "x") + amount;
                drawLabel(text, x, y, w, h);
                return;
            }
            Widget.drawGradientRect(x + 1, y + 1, w - 2, h - 2, 0xff9e9e9e, 0xff848484);
            GlStateManager.color(1F, 1F, 1F, 1F);
            Widget.drawSolidRect(x + 1, y, w - 2, 1, 0xffd6d6d6);
            Widget.drawSolidRect(x, y, 1, h - 1, 0xffd6d6d6);
            Widget.drawSolidRect(x + w - 1, y, 1, 1, 0xff9a9a9a);
            Widget.drawSolidRect(x, y + h - 1, 1, 1, 0xff9a9a9a);
            Widget.drawSolidRect(x + w - 1, y + 1, 1, h - 1, 0xff4a4a4a);
            Widget.drawSolidRect(x + 1, y + h - 1, w - 2, 1, 0xff4a4a4a);
            GlStateManager.color(1F, 1F, 1F, 1F);
            String text = (isShiftDown() ? "-" : "+") + amount;
            drawLabel(text, x, y, w, h);
        }

        @SideOnly(Side.CLIENT)
        private static void drawLabel(String text, int x, int y, int w, int h) {
            var font = Minecraft.getMinecraft().fontRenderer;
            int width = font.getStringWidth(text);
            float scale = Math.min(0.8F, (w - 2F) / Math.max(1, width));
            drawStringSized(text, x + (w - width * scale) / 2, y + (h - font.FONT_HEIGHT * scale) / 2,
                0xffffff, true, scale, false);
            AssemblyPanel.white();
        }

        @Override @SideOnly(Side.CLIENT)
        public void drawInForeground(int mouseX, int mouseY) {
            if (!isMouseOverElement(mouseX, mouseY)) return;
            String[] lines = tooltipLines(isShiftDown());
            List<String> hover = new ArrayList<>(lines.length);
            for (String line : lines) hover.add(line);
            drawHoveringText(ItemStack.EMPTY, hover, 300, mouseX, mouseY);
        }

        @SideOnly(Side.CLIENT)
        private String[] tooltipLines(boolean shift) {
            if (operation == InputBatchOps.Operation.CLEAR) {
                return LocalizationUtils.formatLines(fluid ? "ac.me.clear.fluid" : "ac.me.clear.item");
            }
            if (operation == InputBatchOps.Operation.INITIAL) {
                return LocalizationUtils.formatLines(fluid ? "ac.me.initial.fluid" : "ac.me.initial.item");
            }
            if (operation == InputBatchOps.Operation.MULTIPLY) {
                String key = (shift ? "ac.me.scale.shift." : "ac.me.scale.") + (fluid ? "fluid" : "item");
                return LocalizationUtils.formatLines(key, amount);
            }
            String key = (shift ? "ac.me.add.shift." : "ac.me.add.") + (fluid ? "fluid" : "item");
            return LocalizationUtils.formatLines(key, amount);
        }

        @Override public void handleClientAction(int id, PacketBuffer buffer) {
            if (id != 1 || !InputBatchOps.valid(operation, amount)) return;
            Widget.ClickData click;
            try {
                click = Widget.ClickData.readFromBuf(buffer);
            } catch (RuntimeException ignored) {
                return;
            }
            if (click == null || click.button != 0 || click.isCtrlClick || click.isClient) return;
            if (gui == null || gui.entityPlayer == null || !machine.editable(gui.entityPlayer)) return;
            InputBatchOps.apply(fluid ? machine.buffer.fluids : machine.buffer.items,
                fluid, operation, amount, click.isShiftClick);
            machine.markDirty();
        }
    }
}
