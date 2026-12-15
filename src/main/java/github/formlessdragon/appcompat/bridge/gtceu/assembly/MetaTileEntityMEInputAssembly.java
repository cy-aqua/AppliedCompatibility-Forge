package github.formlessdragon.appcompat.bridge.gtceu.assembly;

import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.*;
import gregtech.api.capability.IDataStickIntractable;
import gregtech.api.capability.IGhostSlotConfigurable;
import gregtech.api.capability.impl.*;
import gregtech.api.gui.*;
import gregtech.api.gui.widgets.GhostCircuitSlotWidget;
import gregtech.api.gui.widgets.ImageWidget;
import gregtech.api.gui.widgets.SlotWidget;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.interfaces.IGregTechTileEntity;
import gregtech.api.metatileentity.multiblock.*;
import gregtech.common.metatileentities.multi.multiblockpart.appeng.slot.*;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.items.IItemHandlerModifiable;

import java.util.Arrays;
import java.util.List;

public final class MetaTileEntityMEInputAssembly extends MEAssembly
        implements IDataStickIntractable, IGhostSlotConfigurable {
    ExportOnlyAEItemList items;
    ExportOnlyAEFluidList fluids;
    private GhostCircuitItemStackHandler circuit;
    private NotifiableItemStackHandler extra;
    final InputBuffer buffer;
    private static final String INTERVAL_KEY = "SyncIntervalTicks";
    private static final int INTERVAL_DATA = 0x4143;
    static final int DEFAULT_INTERVAL = 40;
    private int syncIntervalTicks = DEFAULT_INTERVAL;

    static int clampInterval(int ticks) {
        return Math.max(5, Math.min(200, ticks));
    }

    int intervalTicks() {
        return syncIntervalTicks;
    }

    @Override protected boolean shouldSyncME() {
        // GT's private meUpdateTick advances even while disabled or offline.
        return getOffsetTimer() % syncIntervalTicks == 0;
    }

    void setInterval(int ticks) {
        int next = clampInterval(ticks);
        if (next == syncIntervalTicks) return;
        syncIntervalTicks = next;
        if (!getWorld().isRemote) {
            markDirty();
            writeCustomData(INTERVAL_DATA, buf -> buf.writeInt(next));
        }
    }

    @Override public void writeInitialSyncData(PacketBuffer buf) {
        super.writeInitialSyncData(buf);
        buf.writeInt(syncIntervalTicks);
    }

    @Override public void receiveInitialSyncData(PacketBuffer buf) {
        super.receiveInitialSyncData(buf);
        syncIntervalTicks = clampInterval(buf.readInt());
    }

    @Override public void receiveCustomData(int id, PacketBuffer buf) {
        if (id == INTERVAL_DATA) syncIntervalTicks = clampInterval(buf.readInt());
        else super.receiveCustomData(id, buf);
    }

    public MetaTileEntityMEInputAssembly(ResourceLocation id) {
        super(id, false);
        buffer = new InputBuffer(items.getInventory(), fluids.getInventory());
    }

    @Override public MetaTileEntity createMetaTileEntity(IGregTechTileEntity holder) {
        return new MetaTileEntityMEInputAssembly(metaTileEntityId);
    }

    @Override protected IItemHandlerModifiable createImportItemHandler() {
        items = new ExportOnlyAEItemList(this, InputBuffer.SIZE, this);
        circuit = new GhostCircuitItemStackHandler(this);
        circuit.addNotifiableMetaTileEntity(this);
        extra = new NotifiableItemStackHandler(this, 1, this, false);
        return new ItemHandlerList(Arrays.asList(items, circuit, extra));
    }

    @Override protected FluidTankList createImportFluidHandler() {
        fluids = new ExportOnlyAEFluidList(this, InputBuffer.SIZE, this);
        for (int i = 0; i < InputBuffer.SIZE; i++) {
            fluids.getInventory()[i] = new TaggedTank(this);
        }
        return new FluidTankList(false, fluids.getInventory());
    }

    static final class TaggedTank extends ExportOnlyAEFluidSlot {
        TaggedTank(MetaTileEntity holder) { super(holder, holder); }

        @Override public FluidStack drain(int amount, boolean commit) {
            if (amount <= 0 || getStock() == null) return null;
            FluidStack result = getStock().getFluidStack();
            result.amount = Math.min(result.amount, amount);
            if (commit) super.drain(result.amount, true);
            return result;
        }
    }

    @Override public List<MultiblockAbility<?>> getAbilities() {
        return List.of(MultiblockAbility.IMPORT_ITEMS, MultiblockAbility.IMPORT_FLUIDS);
    }

    @Override public void registerAbilities(AbilityInstances abilities) {
        if (abilities.isKey(MultiblockAbility.IMPORT_ITEMS)) abilities.add(importItems);
        if (abilities.isKey(MultiblockAbility.IMPORT_FLUIDS)) abilities.addAll(Arrays.asList(buffer.fluids));
    }

    @Override void transfer(IMEMonitor<IAEItemStack> itemNet, IMEMonitor<IAEFluidStack> fluidNet) {
        var source = getActionSource();
        for (var slot : buffer.items) InputBuffer.balance(slot, itemNet, source);
        for (var tank : buffer.fluids) InputBuffer.balance(tank, fluidNet, source);
    }

    @Override public boolean hasGhostCircuitInventory() { return true; }

    @Override public void setGhostCircuitConfig(int value) {
        if (value >= -1 && value <= 32 && value != circuit.getCircuitValue()) {
            circuit.setCircuitValue(value);
            markDirty();
        }
    }

    @Override void save(NBTTagCompound tag) {
        tag.setInteger(INTERVAL_KEY, syncIntervalTicks);
        tag.setTag("Inputs", buffer.write(false, circuit.getCircuitValue()));
        tag.setTag("Extra", extra.serializeNBT());
    }

    @Override void restore(NBTTagCompound tag) {
        syncIntervalTicks = tag.hasKey(INTERVAL_KEY, 3) ? clampInterval(tag.getInteger(INTERVAL_KEY)) : DEFAULT_INTERVAL;
        circuit.setCircuitValue(buffer.read(tag.getCompoundTag("Inputs"), false, -1));
        if (tag.hasKey("Extra", 10)) extra.deserializeNBT(tag.getCompoundTag("Extra"));
    }

    @Override public void onDataStickLeftClick(EntityPlayer player, ItemStack stick) {
        if (player.world.isRemote || !player.canPlayerEdit(getPos(), getFrontFacing(), stick)) return;
        NBTTagCompound settings = buffer.write(true, circuit.getCircuitValue());
        settings.setInteger(INTERVAL_KEY, syncIntervalTicks);
        stick.setTagCompound(settings);
        stick.setTranslatableName(getMetaFullName());
        player.sendStatusMessage(new TextComponentTranslation("gregtech.machine.me.import_copy_settings"), true);
    }

    @Override public boolean onDataStickRightClick(EntityPlayer player, ItemStack stick) {
        NBTTagCompound tag = stick.getTagCompound();
        if (tag == null || !(tag.hasKey("MEInputBus", 10) || tag.hasKey("MEInputHatch", 10))
                || !player.canPlayerEdit(getPos(), getFrontFacing(), stick)) return false;
        if (!player.world.isRemote) {
            if (tag.hasKey(INTERVAL_KEY, 3)) setInterval(tag.getInteger(INTERVAL_KEY));
            setGhostCircuitConfig(buffer.read(tag, true, circuit.getCircuitValue()));
            markDirty();
            player.sendStatusMessage(new TextComponentTranslation("gregtech.machine.me.import_paste_settings"), true);
        }
        return true;
    }

    SlotWidget circuitSlot() {
        return new GhostCircuitSlotWidget(circuit, 0, 169, 91)
            .setBackgroundTexture(GuiTextures.SLOT, GuiTextures.INT_CIRCUIT_OVERLAY)
            .setConsumer(slot -> {
                int value = circuit.getCircuitValue();
                String display = value == GhostCircuitItemStackHandler.NO_CONFIG
                    ? new TextComponentTranslation("gregtech.gui.configurator_slot.no_value").getFormattedText()
                    : String.valueOf(value);
                slot.setTooltipText("gregtech.gui.configurator_slot.tooltip", display);
            });
    }

    @Override protected ModularUI createUI(EntityPlayer player) {
        return ModularUI.builder(GuiTextures.BACKGROUND, AssemblyLayout.INPUT_WIDTH, AssemblyLayout.INPUT_HEIGHT)
            .widget(new AssemblyPanel(this))
            .label(8, 5, getMetaFullName(), AssemblyPanel.INK)
            .dynamicLabel(8, 15, () -> I18n.format(isOnline()
                ? "gregtech.gui.me_network.online"
                : "gregtech.gui.me_network.offline"), AssemblyPanel.INK)
            .label(AssemblyLayout.INPUT_PLAYER_X, 114, "container.inventory", AssemblyPanel.INK)
            .widget(new ImageWidget(170, 29, 17, 17, GuiTextures.GREGTECH_LOGO).setIgnoreColor(true))
            .widget(new PowerButton(169, 47, 18, 18, this).setTooltipText("ac.me.toggle"))
            .widget(new SlotWidget(extra, 0, 169, 69).setBackgroundTexture(GuiTextures.SLOT)
                .setTooltipText("gregtech.gui.me_bus.extra_slot"))
            .widget(circuitSlot())
            .widget(new InputWidgets(this))
            .widget(new InputButtons(this))
            .widget(new RefreshField(this, player))
            .bindPlayerInventory(player.inventory, GuiTextures.SLOT,
                AssemblyLayout.INPUT_PLAYER_X, AssemblyLayout.INPUT_PLAYER_Y)
            .build(getHolder(), player);
    }
}
