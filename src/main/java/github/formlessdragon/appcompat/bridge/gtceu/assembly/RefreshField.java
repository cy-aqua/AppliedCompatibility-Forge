package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import gregtech.api.gui.GuiTextures;
import gregtech.api.gui.IRenderContext;
import gregtech.api.gui.widgets.TextFieldWidget2;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

final class RefreshField extends TextFieldWidget2 {
    private static final Pattern DIGITS = Pattern.compile("[0-9]{0,3}");
    private final MetaTileEntityMEInputAssembly machine;

    RefreshField(MetaTileEntityMEInputAssembly machine, EntityPlayer player) {
        super(264, 10, 32, 10, () -> Integer.toString(machine.intervalTicks()), text -> {
            if (DIGITS.matcher(text).matches() && (player.world.isRemote || machine.editable(player))) {
                machine.setInterval(parse(text));
            }
        });
        this.machine = machine;
        setMaxLength(3);
        setAllowedChars(DIGITS);
        setValidator(text -> Integer.toString(parse(text)));
        setCentered(true);
    }

    static int parse(String text) {
        return text.isEmpty() ? MetaTileEntityMEInputAssembly.DEFAULT_INTERVAL
            : MetaTileEntityMEInputAssembly.clampInterval(Integer.parseInt(text));
    }

    private static String seconds(int ticks) {
        return String.format(Locale.ROOT, "%.2fs", ticks / 20.0);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInBackground(int mouseX, int mouseY, float partialTicks, IRenderContext context) {
        int x = getPosition().x, y = getPosition().y;
        AssemblyPanel.label(I18n.format("ac.me.refresh"), x - 48, y, 45, AssemblyPanel.INK, false);
        GuiTextures.DISPLAY.draw(x - 2, y - 3, 36, 15);
        AssemblyPanel.white();
        super.drawInBackground(mouseX, mouseY, partialTicks, context);
        AssemblyPanel.label("= " + seconds(parse(getText())), x + 37, y, 48, AssemblyPanel.INK, false);
    }

    @Override @SideOnly(Side.CLIENT)
    public void drawInForeground(int mouseX, int mouseY) {
        int dx = mouseX - getPosition().x, dy = mouseY - getPosition().y;
        if (dx < -48 || dx >= 85 || dy < -3 || dy >= 12) return;
        int ticks = machine.intervalTicks();
        drawHoveringText(ItemStack.EMPTY, List.of(
            I18n.format("ac.me.refresh.current", ticks + " ticks (" + seconds(ticks) + ")"),
            I18n.format("ac.me.refresh.range", "5 ~ 200 ticks (0.25s ~ 10.00s)"),
            I18n.format("ac.me.refresh.warning", "5~10 ticks")), 300, mouseX, mouseY);
    }
}
