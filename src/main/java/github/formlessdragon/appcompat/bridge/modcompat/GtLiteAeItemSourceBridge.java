package github.formlessdragon.appcompat.bridge.modcompat;

import ae2.api.implementations.items.WirelessTerminalApi;
import ae2.api.networking.energy.IEnergySource;
import ae2.api.networking.security.IActionSource;
import ae2.api.stacks.AEItemKey;
import ae2.api.storage.MEStorage;
import ae2.api.storage.StorageHelper;
import ae2.me.helpers.PlayerSource;
import github.formlessdragon.appcompat.AppliedCompatibility;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * AE2 Supergiant bridge for GTLiteCore's {@code AEItemSource} (used by {@code MultiblockAutoBuilder}).
 * <p>
 * GTLiteCore's original {@code AEItemSource} checks classic {@code IWirelessTermHandler}, constructs
 * the removed {@code appeng.helpers.WirelessTerminalGuiObject}, and catches only {@link Exception}
 * (not {@link LinkageError}/{@link NoClassDefFoundError}). This bridge resolves the player's
 * connected AE2 Supergiant wireless terminals (across both player inventory and Baubles slots) via
 * {@link WirelessTerminalApi#findUsableWirelessTermOfPlayer} and performs powered extraction and
 * insertion through {@link StorageHelper}, while containing all {@link Throwable}s so missing
 * optional classes or runtime errors never crash multiblock auto-building.
 * <p>
 * Keeps zero hard links to GTLiteCore classes.
 */
public final class GtLiteAeItemSourceBridge {

    private GtLiteAeItemSourceBridge() {
    }

    /** Abstraction over a single connected wireless terminal for pure offline unit testing. */
    interface TerminalStorage {
        long extractOne(ItemStack candidate);

        long insertUpTo(ItemStack stack, long maxAmount);
    }

    /**
     * Attempts to extract 1 matching item from {@code candidates} using any connected AE2S
     * wireless terminal carried by {@code player}. Returns a count-1 {@link ItemStack} copy on
     * success, or {@code null} otherwise.
     */
    @Nullable
    public static ItemStack extract(@Nullable final EntityPlayer player,
                                    @Nullable final List<ItemStack> candidates) {
        if (player == null || candidates == null || candidates.isEmpty()) {
            return null;
        }
        if (!(player instanceof EntityPlayerMP serverPlayer)) {
            return null;
        }
        try {
            final ItemStack[] extractedResult = new ItemStack[1];
            WirelessTerminalApi.findUsableWirelessTermOfPlayer(serverPlayer, ctx -> {
                final ItemStack got = tryExtractFromContext(serverPlayer, ctx, candidates);
                if (got != null && !got.isEmpty()) {
                    extractedResult[0] = got;
                    return true;
                }
                return false;
            });
            return extractedResult[0];
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("GTLiteCore AEItemSource.extract failed cleanly under AE2S", t);
            return null;
        }
    }

    /**
     * Attempts to insert {@code stack} into the ME network of any connected AE2S wireless terminal
     * carried by {@code player}. Shrinks {@code stack} by any partially inserted amount and returns
     * {@code true} if the entire stack was inserted (or {@code stack} was already empty).
     */
    public static boolean insert(@Nullable final EntityPlayer player, @Nullable final ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        if (!(player instanceof EntityPlayerMP serverPlayer)) {
            return false;
        }
        try {
            final AEItemKey key = AEItemKey.of(stack);
            if (key == null) {
                return false;
            }
            WirelessTerminalApi.findUsableWirelessTermOfPlayer(serverPlayer, ctx -> {
                if (stack.isEmpty()) {
                    return true;
                }
                final MEStorage storage = ctx != null && ctx.host() != null ? ctx.host().getInventory() : null;
                final IEnergySource energy = ctx != null ? ctx.energySource() : null;
                if (storage == null || energy == null) {
                    return false;
                }
                final int remaining = stack.getCount();
                if (remaining <= 0) {
                    return true;
                }
                final IActionSource source = new PlayerSource(serverPlayer, ctx.actionHost());
                final long inserted = StorageHelper.poweredInsert(energy, storage, key, remaining, source);
                if (inserted > 0L) {
                    stack.shrink((int) Math.min(inserted, remaining));
                }
                return stack.isEmpty();
            });
            return stack.isEmpty();
        } catch (final Throwable t) {
            AppliedCompatibility.LOGGER.warn("GTLiteCore AEItemSource.insert failed cleanly under AE2S", t);
            return false;
        }
    }

    @Nullable
    private static ItemStack tryExtractFromContext(final EntityPlayerMP player,
                                                   @Nullable final WirelessTerminalApi.TerminalContext ctx,
                                                   final List<ItemStack> candidates) {
        final MEStorage storage = ctx != null && ctx.host() != null ? ctx.host().getInventory() : null;
        final IEnergySource energy = ctx != null ? ctx.energySource() : null;
        if (storage == null || energy == null) {
            return null;
        }
        final IActionSource source = new PlayerSource(player, ctx.actionHost());
        for (int i = 0; i < candidates.size(); i++) {
            final ItemStack candidate = candidates.get(i);
            if (candidate == null || candidate.isEmpty()) {
                continue;
            }
            final AEItemKey key = AEItemKey.of(candidate);
            if (key == null) {
                continue;
            }
            final long extracted = StorageHelper.poweredExtraction(energy, storage, key, 1L, source);
            if (extracted > 0L) {
                final ItemStack copy = candidate.copy();
                copy.setCount(1);
                return copy;
            }
        }
        return null;
    }

    /** Pure testable extraction loop mirroring {@link #extract(EntityPlayer, List)}. */
    @Nullable
    static ItemStack extractFromTerminals(@Nullable final List<TerminalStorage> terminals,
                                          @Nullable final List<ItemStack> candidates) {
        if (terminals == null || terminals.isEmpty() || candidates == null || candidates.isEmpty()) {
            return null;
        }
        for (int t = 0; t < terminals.size(); t++) {
            final TerminalStorage terminal = terminals.get(t);
            if (terminal == null) {
                continue;
            }
            for (int c = 0; c < candidates.size(); c++) {
                final ItemStack candidate = candidates.get(c);
                if (candidate == null || candidate.isEmpty()) {
                    continue;
                }
                try {
                    if (terminal.extractOne(candidate) > 0L) {
                        final ItemStack copy = candidate.copy();
                        copy.setCount(1);
                        return copy;
                    }
                } catch (final Throwable ignored) {
                    break;
                }
            }
        }
        return null;
    }

    /** Pure testable insertion loop mirroring {@link #insert(EntityPlayer, ItemStack)}. */
    static boolean insertIntoTerminals(@Nullable final List<TerminalStorage> terminals,
                                       @Nullable final ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return true;
        }
        if (terminals == null || terminals.isEmpty()) {
            return false;
        }
        for (int t = 0; t < terminals.size(); t++) {
            if (stack.isEmpty()) {
                return true;
            }
            final TerminalStorage terminal = terminals.get(t);
            if (terminal == null) {
                continue;
            }
            final int remaining = stack.getCount();
            if (remaining <= 0) {
                return true;
            }
            try {
                final long inserted = terminal.insertUpTo(stack, remaining);
                if (inserted > 0L) {
                    stack.shrink((int) Math.min(inserted, remaining));
                }
            } catch (final Throwable ignored) {
                // Continue to remaining terminals without propagating LinkageError/runtime errors.
            }
        }
        return stack.isEmpty();
    }
}
