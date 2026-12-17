package github.formlessdragon.appcompat.mixin.gtworkbench;

import com.cleanroommc.modularui.utils.MouseData;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.OutputSlotBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchContracts.RecipeLogicBridge;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchHelper;
import github.formlessdragon.appcompat.bridge.craftingstation.GtWorkbenchRuntimeBridge;
import gregtech.common.metatileentities.storage.CraftingRecipeLogic;
import gregtech.common.metatileentities.storage.CraftingRecipeMemory;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.fml.common.FMLCommonHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.List;

/**
 * Fixes GregTech #2901 {@code CraftingOutputSlot$CraftingSlotSH} bugs (item:144 / Bug 28):
 * <ul>
 *     <li><b>C1:</b> Re-validates live availability on every craft iteration during shift-click.</li>
 *     <li><b>C3:</b> Updates {@code player.inventory.setItemStack} immediately on the server and
 *     sends {@code SPacketSetSlot(-1, -1, cursor)} so rapid clicks never read a stale cursor or
 *     consume ingredients without output.</li>
 *     <li><b>C4:</b> Rebinds to the current session's {@link CraftingRecipeLogic} and
 *     {@link CraftingRecipeMemory} from {@code PanelSyncManager} in {@code init}.</li>
 *     <li><b>C5:</b> Simulates full-stack fit before every shift-click craft and never voids
 *     overflow crafted items.</li>
 *     <li><b>H8:</b> Fixes {@code Math.max -> Math.min} slot stack limit clamping.</li>
 *     <li><b>H10:</b> Prioritizes {@code player_inventory} slots ahead of workbench/connected slots.</li>
 *     <li><b>M1:</b> Fixes {@code canStack} off-by-one ({@code <=} instead of {@code <}) so
 *     shift-click crafts full stacks (64 / 16).</li>
 *     <li><b>M2:</b> Ignores non-crafting mouse buttons (only left=0 / right=1).</li>
 *     <li><b>M3:</b> Passes {@code craftedStack.getCount()} to {@code ItemStack.onCrafting}.</li>
 * </ul>
 */
@Mixin(targets = "gregtech.common.mui.widget.workbench.CraftingOutputSlot$CraftingSlotSH", remap = false)
public abstract class MixinCraftingOutputSlotSH extends SyncHandler {

    @Shadow
    @Final
    @Mutable
    private CraftingRecipeLogic recipeLogic;

    @Shadow
    @Final
    private List<ModularSlot> shiftClickSlots;

    @Shadow
    public abstract ItemStack getOutputStack();

    @Unique
    private static volatile Field appcompat$slotField;

    @Unique
    @Nullable
    private OutputSlotBridge appcompat$getOutputSlotBridge() {
        try {
            Field f = appcompat$slotField;
            if (f == null) {
                f = this.getClass().getDeclaredField("slot");
                f.setAccessible(true);
                appcompat$slotField = f;
            }
            final Object value = f.get(this);
            return value instanceof OutputSlotBridge bridge ? bridge : null;
        } catch (final Throwable ignored) {
            return null;
        }
    }

    // C4 & H10: Rebind to per-session recipe_logic/recipe_memory and prioritize player inventory first.
    @Inject(
        method = "init(Ljava/lang/String;Lcom/cleanroommc/modularui/value/sync/PanelSyncManager;)V",
        at = @At("TAIL"),
        require = 1
    )
    private void appcompat$initSessionAndOrderSlots(
        final String key,
        final PanelSyncManager syncManager,
        final CallbackInfo ci
    ) {
        if (syncManager != null) {
            final SyncHandler logicHandler = syncManager.getSyncHandler("recipe_logic:0");
            final SyncHandler memoryHandler = syncManager.getSyncHandler("recipe_memory:0");
            if (logicHandler instanceof CraftingRecipeLogic sessionLogic) {
                this.recipeLogic = sessionLogic;
                final OutputSlotBridge outputBridge = this.appcompat$getOutputSlotBridge();
                if (outputBridge != null) {
                    outputBridge.appcompat$rebindSession(
                        sessionLogic,
                        memoryHandler instanceof CraftingRecipeMemory ? memoryHandler : null
                    );
                }
            }
            // H10 + ModularUI late-bound player_inventory fix: PlayerSlotGroup is still empty during
            // CraftingSlotSH.init because player:0..35 ItemSlotSH.init runs later. Refresh once the
            // panel opens (after all ItemSlotSH.init have completed) and immediately for any already
            // populated groups.
            final List<ModularSlot> targetSlots = this.shiftClickSlots;
            syncManager.addOpenListener(player -> GtWorkbenchRuntimeBridge.refreshShiftClickSlots(syncManager, targetSlots));
            GtWorkbenchRuntimeBridge.refreshShiftClickSlots(syncManager, targetSlots);
        } else {
            GtWorkbenchRuntimeBridge.refreshShiftClickSlots(null, this.shiftClickSlots);
        }
    }

    // M1: Fix off-by-one (< -> <=) in canStack.
    @Inject(
        method = "canStack(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private static void appcompat$canStackInclusive(
        final ItemStack a,
        final ItemStack b,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        cir.setReturnValue(GtWorkbenchHelper.canStackAdditionalOutput(a, b));
    }

    // C5 & H8: Full-stack simulation & Math.min-clamped non-voiding insertion in quickTransfer.
    @Inject(
        method = "quickTransfer(Lnet/minecraft/item/ItemStack;Z)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$quickTransferSafe(
        final ItemStack fromStack,
        final boolean simulate,
        final CallbackInfoReturnable<Boolean> cir
    ) {
        if (this.isValid() && this.getSyncManager() != null) {
            GtWorkbenchRuntimeBridge.refreshShiftClickSlots(this.getSyncManager(), this.shiftClickSlots);
        }
        if (simulate) {
            cir.setReturnValue(GtWorkbenchHelper.canFitEntireStack(
                this.shiftClickSlots,
                fromStack,
                GtWorkbenchRuntimeBridge::isSlotEnabled
            ));
        } else {
            final EntityPlayer player = this.isValid() && this.getSyncManager() != null
                ? this.getSyncManager().getPlayer()
                : null;
            cir.setReturnValue(GtWorkbenchHelper.insertStackIntoSlots(
                this.shiftClickSlots,
                fromStack,
                player,
                GtWorkbenchRuntimeBridge::isSlotEnabled
            ));
        }
    }

    // M3: Pass actual crafted stack count to onCrafting instead of hardcoded 1.
    @Inject(
        method = "handleItemCraft(Lnet/minecraft/item/ItemStack;Lnet/minecraft/entity/player/EntityPlayer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$handleItemCraftAccurateCount(
        final ItemStack craftedStack,
        final EntityPlayer player,
        final CallbackInfo ci
    ) {
        if (craftedStack == null || craftedStack.isEmpty()) {
            ci.cancel();
            return;
        }
        this.appcompat$fireCraftHooks(craftedStack, player);
        ci.cancel();
    }

    // C1, C3, C5, H8, H10, M1, M2, M3: Server-authoritative cursor & non-voiding shift-click loop.
    @Inject(
        method = "readOnServer(ILnet/minecraft/network/PacketBuffer;)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void appcompat$readOnServerAuthoritative(
        final int id,
        final PacketBuffer buf,
        final CallbackInfo ci
    ) {
        if (id != 2) { // SYNC_CLICK
            ci.cancel();
            return;
        }

        if (!this.isValid() || this.getSyncManager() == null) {
            ci.cancel();
            return;
        }
        final EntityPlayer player = this.getSyncManager().getPlayer();
        final MouseData data = MouseData.readPacket(buf);
        if (player == null || !GtWorkbenchHelper.isCraftMouseButtonAllowed(data.mouseButton)) {
            ci.cancel();
            return;
        }
        GtWorkbenchRuntimeBridge.refreshShiftClickSlots(this.getSyncManager(), this.shiftClickSlots);

        final EntityPlayer previousPlayer = ForgeHooks.getCraftingPlayer();
        ForgeHooks.setCraftingPlayer(player);
        try {
            if (!this.recipeLogic.isRecipeValid()) {
                ci.cancel();
                return;
            }
            final ItemStack previewOutput = this.getOutputStack();
            if (previewOutput == null || previewOutput.isEmpty()) {
                ci.cancel();
                return;
            }

            final RecipeLogicBridge logicBridge = (RecipeLogicBridge) (Object) this.recipeLogic;

            if (data.shift) {
                if (!GtWorkbenchHelper.canFitEntireStack(
                    this.shiftClickSlots,
                    previewOutput,
                    GtWorkbenchRuntimeBridge::isSlotEnabled
                )) {
                    ci.cancel();
                    return;
                }
                final ItemStack firstCrafted = logicBridge.appcompat$performRecipeAndGetOutput(player);
                if (firstCrafted.isEmpty()) {
                    ci.cancel();
                    return;
                }
                this.appcompat$fireCraftHooks(firstCrafted, player);
                final ItemStack accumulated = firstCrafted.copy();

                int safetyIterations = 64;
                while (safetyIterations-- > 0) {
                    if (!this.recipeLogic.isRecipeValid()) {
                        break;
                    }
                    final ItemStack nextPreview = this.getOutputStack();
                    if (nextPreview == null || nextPreview.isEmpty()) {
                        break;
                    }
                    if (!GtWorkbenchHelper.canStackAdditionalOutput(accumulated, nextPreview)) {
                        break;
                    }
                    final ItemStack projected = accumulated.copy();
                    projected.grow(nextPreview.getCount());
                    if (!GtWorkbenchHelper.canFitEntireStack(
                        this.shiftClickSlots,
                        projected,
                        GtWorkbenchRuntimeBridge::isSlotEnabled
                    )) {
                        break;
                    }
                    final ItemStack nextCrafted = logicBridge.appcompat$performRecipeAndGetOutput(player);
                    if (nextCrafted.isEmpty()) {
                        break;
                    }
                    if (GtWorkbenchHelper.canStackAdditionalOutput(accumulated, nextCrafted)) {
                        accumulated.grow(nextCrafted.getCount());
                        this.appcompat$fireCraftHooks(nextCrafted, player);
                    } else {
                        this.appcompat$fireCraftHooks(nextCrafted, player);
                        GtWorkbenchHelper.insertStackIntoSlots(
                            this.shiftClickSlots,
                            nextCrafted.copy(),
                            player,
                            GtWorkbenchRuntimeBridge::isSlotEnabled
                        );
                        break;
                    }
                }

                GtWorkbenchHelper.insertStackIntoSlots(
                    this.shiftClickSlots,
                    accumulated,
                    player,
                    GtWorkbenchRuntimeBridge::isSlotEnabled
                );
                // Re-sync availability after bulk insertion in case crafted outputs entered internal/connected slots.
                logicBridge.appcompat$refreshAvailabilityNow();
            } else {
                final ItemStack currentCursor = player.inventory.getItemStack();
                if (!GtWorkbenchHelper.canTakeOutputToCursor(currentCursor, previewOutput)) {
                    ci.cancel();
                    return;
                }
                final ItemStack crafted = logicBridge.appcompat$performRecipeAndGetOutput(player);
                if (crafted.isEmpty()) {
                    ci.cancel();
                    return;
                }
                this.appcompat$fireCraftHooks(crafted, player);

                if (GtWorkbenchHelper.canTakeOutputToCursor(player.inventory.getItemStack(), crafted)) {
                    GtWorkbenchHelper.applyServerCursorResult(player, crafted);
                } else {
                    GtWorkbenchHelper.insertStackIntoSlots(
                        this.shiftClickSlots,
                        crafted.copy(),
                        player,
                        GtWorkbenchRuntimeBridge::isSlotEnabled
                    );
                }
            }
        } finally {
            ForgeHooks.setCraftingPlayer(previousPlayer);
        }
        ci.cancel();
    }

    @Unique
    private void appcompat$fireCraftHooks(final ItemStack craftedStack, final EntityPlayer player) {
        FMLCommonHandler.instance().firePlayerCraftingEvent(
            player,
            craftedStack,
            this.recipeLogic.getCraftingMatrix()
        );
        craftedStack.onCrafting(player.world, player, craftedStack.getCount());
        final OutputSlotBridge outputBridge = this.appcompat$getOutputSlotBridge();
        if (outputBridge != null) {
            outputBridge.appcompat$notifyRecipePerformed(craftedStack);
        }
    }
}
