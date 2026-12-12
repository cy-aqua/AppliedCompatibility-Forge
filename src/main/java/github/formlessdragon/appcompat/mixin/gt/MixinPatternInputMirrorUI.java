package github.formlessdragon.appcompat.mixin.gt;

import codechicken.lib.raytracer.CuboidRayTraceResult;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import github.formlessdragon.appcompat.bridge.gtceu.MirrorMasterResolver;
import github.formlessdragon.appcompat.bridge.gtceu.PatternMirrorUiBuilder;
import gregtech.common.items.MetaItems;
import gregtech.common.metatileentities.multi.multiblockpart.MetaTileEntityMultiblockNotifiablePart;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Enables a strictly read-only MUI2 interface on {@code PartMachineMECraftingPatternInputMirror}
 * while preserving {@code IDataStickIntractable} data-stick binding and validating the bound master
 * state before opening the UI.
 */
@Mixin(remap = false,
    targets = "gregtechlite.gtlitecore.common.metatileentity.part.PartMachineMECraftingPatternInputMirror")
public abstract class MixinPatternInputMirrorUI extends MetaTileEntityMultiblockNotifiablePart {

    protected MixinPatternInputMirrorUI(ResourceLocation metaTileEntityId, int tier, boolean isExportHatch) {
        super(metaTileEntityId, tier, isExportHatch);
    }

    @Override
    public boolean usesMui2() {
        return true;
    }

    @Override
    public boolean onRightClick(EntityPlayer playerIn, EnumHand hand, EnumFacing facing,
                                CuboidRayTraceResult hitResult) {
        if (playerIn == null) {
            return super.onRightClick(null, hand, facing, hitResult);
        }
        ItemStack held = playerIn.getHeldItem(hand);
        // Never interfere with IDataStickIntractable binding or sneak interactions.
        if (MetaItems.TOOL_DATA_STICK.isItemEqual(held) || playerIn.isSneaking()) {
            return super.onRightClick(playerIn, hand, facing, hitResult);
        }
        if (getWorld() == null || getWorld().isRemote) {
            return true;
        }
        MirrorMasterResolver.Resolution res = MirrorMasterResolver.resolve(this);
        if (!res.isValid()) {
            playerIn.sendMessage(MirrorMasterResolver.buildErrorMessage(res.status()));
            return true;
        }
        return super.onRightClick(playerIn, hand, facing, hitResult);
    }

    @Override
    public ModularPanel buildUI(PosGuiData guiData, PanelSyncManager syncManager, UISettings settings) {
        return PatternMirrorUiBuilder.build(this, guiData, syncManager, settings);
    }
}
