package github.formlessdragon.appcompat.bridge.gtcircuit;

import com.cleanroommc.modularui.drawable.ItemDrawable;
import com.cleanroommc.modularui.factory.HandGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.MouseData;
import gregtech.api.recipes.ingredients.IntCircuitIngredient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.server.SPacketSetSlot;
import net.minecraft.util.EnumHand;

import javax.annotation.Nullable;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/**
 * Dual-side safe runtime helper for GregTech #2901 {@code IntCircuitBehaviour} held-circuit
 * switching (item:148).
 * <p>
 * Replaces {@code IntCircuitBehaviour.lambda$buildUI$0}'s client-only
 * {@code Interactable.hasShiftDown()} ({@code GuiScreen.isShiftKeyDown()}) call with
 * {@link MouseData#shift} / {@link MouseData#isClient()}, validates that the player still holds an
 * integrated circuit in the active hand before mutating it, updates client preview / shift-close
 * only on the client side, and flushes server container / off-hand slot synchronization so the
 * selected circuit never reverts on dedicated servers or singleplayer.
 * <p>
 * Lives outside any mixin package to preserve SpongeMixin bytecode isolation and contains zero
 * references to {@code net.minecraft.client.*}, {@code GuiScreen}, or {@code Interactable}.
 */
public final class GtIntCircuitRuntimeBridge {

    public static final int CIRCUIT_MIN = 0;
    public static final int CIRCUIT_MAX = 32;

    /**
     * Vanilla {@link SPacketSetSlot} window ID that writes directly into
     * {@code EntityPlayer.inventory.setInventorySlotContents(slot, stack)} on the client even while
     * a non-inventory {@link Container} (such as ModularUI's {@code ModularContainer}) is open.
     */
    public static final int WINDOW_ID_PLAYER_INVENTORY_DIRECT = -2;

    private GtIntCircuitRuntimeBridge() {
    }

    /**
     * Entry point invoked by {@code MixinIntCircuitBehaviour} in place of
     * {@code IntCircuitBehaviour.lambda$buildUI$0}.
     */
    public static void handleCircuitSelection(
        final int configIndex,
        @Nullable final HandGuiData guiData,
        @Nullable final ItemDrawable circuitPreview,
        @Nullable final ModularPanel panel,
        @Nullable final MouseData mouseData
    ) {
        if (guiData == null) {
            return;
        }
        final EntityPlayer player = guiData.getPlayer();
        final EnumHand hand = guiData.getHand();
        final boolean isClient = mouseData != null
            ? mouseData.isClient()
            : (player != null && player.world != null && player.world.isRemote);
        final boolean shiftDown = mouseData != null && mouseData.shift;

        applyCircuitSelection(
            configIndex,
            player,
            hand,
            isClient,
            shiftDown,
            IntCircuitIngredient::isIntegratedCircuit,
            IntCircuitIngredient::getIntegratedCircuit,
            circuitPreview != null ? circuitPreview::setItem : null,
            panel != null ? panel::animateClose : null,
            null
        );
    }

    /**
     * Pure dual-side selection + inventory sync core, decoupled from GregTech static item
     * registration so it can be exercised directly in isolated offline JUnit tests.
     *
     * @return {@code true} if the held circuit stack was valid and updated; {@code false} if
     * rejected due to invalid index, null inputs, or non-circuit held stack.
     */
    public static boolean applyCircuitSelection(
        final int configIndex,
        @Nullable final EntityPlayer player,
        @Nullable final EnumHand hand,
        final boolean isClient,
        final boolean shiftDown,
        @Nullable final Predicate<ItemStack> isCircuitPredicate,
        @Nullable final IntFunction<ItemStack> circuitFactory,
        @Nullable final Consumer<ItemStack> previewUpdater,
        @Nullable final Runnable panelCloser,
        @Nullable final Consumer<SPacketSetSlot> directSlotPacketSender
    ) {
        if (configIndex < CIRCUIT_MIN || configIndex > CIRCUIT_MAX) {
            return false;
        }
        if (player == null || hand == null || isCircuitPredicate == null || circuitFactory == null) {
            return false;
        }

        final ItemStack current = player.getHeldItem(hand);
        if (current == null || current.isEmpty() || !isCircuitPredicate.test(current)) {
            return false;
        }

        final ItemStack next = circuitFactory.apply(configIndex);
        if (next == null || next.isEmpty()) {
            return false;
        }
        next.setCount(current.getCount());

        player.setHeldItem(hand, next);
        if (player.inventory != null) {
            player.inventory.markDirty();
        }

        if (isClient) {
            if (previewUpdater != null) {
                previewUpdater.accept(next);
            }
            if (shiftDown && panelCloser != null) {
                panelCloser.run();
            }
        } else {
            syncServerHeldItem(player, hand, next, directSlotPacketSender);
        }

        return true;
    }

    /**
     * Flushes server-side container changes and ensures off-hand updates reach the client
     * immediately even while {@code ModularContainer} (which only binds {@code PlayerMainInvWrapper}
     * slots {@code 0..35}) is open.
     */
    public static void syncServerHeldItem(
        final EntityPlayer player,
        final EnumHand hand,
        final ItemStack updatedStack,
        @Nullable final Consumer<SPacketSetSlot> directSlotPacketSender
    ) {
        final Container openContainer = player.openContainer;
        final Container inventoryContainer = player.inventoryContainer;

        if (openContainer != null) {
            openContainer.detectAndSendChanges();
        } else if (inventoryContainer != null) {
            inventoryContainer.detectAndSendChanges();
        }

        // ModularUI binds only PlayerMainInvWrapper (slots 0..35) to ModularContainer, not
        // offHandInventory[0]. Send a direct InventoryPlayer slot update (windowId = -2, slot = 40)
        // when switching a circuit held in OFF_HAND while a non-inventory container is open, without
        // prematurely advancing inventoryContainer's diff cache so closeContainer() still reconciles.
        if (hand == EnumHand.OFF_HAND && openContainer != null && openContainer != inventoryContainer) {
            final int offhandSlotIndex = resolveOffhandInventorySlotIndex(player);
            final SPacketSetSlot packet = new SPacketSetSlot(
                WINDOW_ID_PLAYER_INVENTORY_DIRECT,
                offhandSlotIndex,
                updatedStack.copy()
            );
            if (directSlotPacketSender != null) {
                directSlotPacketSender.accept(packet);
            } else if (player instanceof EntityPlayerMP mp && mp.connection != null) {
                mp.connection.sendPacket(packet);
            }
        }
    }

    static int resolveOffhandInventorySlotIndex(final EntityPlayer player) {
        if (player.inventory != null) {
            return player.inventory.mainInventory.size() + player.inventory.armorInventory.size();
        }
        return 40;
    }
}
