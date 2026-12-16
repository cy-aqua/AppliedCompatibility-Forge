package appeng.api.features;

import ae2.api.features.P2PTunnelAttunement;
import appeng.api.config.TunnelType;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import javax.annotation.Nullable;

public interface IP2PTunnelRegistry {

    @Nullable
    default TunnelType getTunnelTypeByItem(@Nullable final ItemStack trigger) {
        if (trigger == null || trigger.isEmpty()) {
            return null;
        }
        try {
            final ItemStack tunnel = P2PTunnelAttunement.getTunnelPartByTriggerItem(trigger);
            if (tunnel == null || tunnel.isEmpty()) {
                return null;
            }
            final Item item = tunnel.getItem();
            final ResourceLocation id = item != null ? item.getRegistryName() : null;
            return resolveTunnelType(id);
        } catch (final Throwable ignored) {
            return null;
        }
    }

    @Nullable
    static TunnelType resolveTunnelType(@Nullable final ResourceLocation tunnelId) {
        if (tunnelId == null) {
            return null;
        }
        if (tunnelId.equals(P2PTunnelAttunement.ME_TUNNEL)) {
            return TunnelType.ME;
        }
        if (tunnelId.equals(P2PTunnelAttunement.ENERGY_TUNNEL)) {
            return TunnelType.FE_POWER;
        }
        if (tunnelId.equals(P2PTunnelAttunement.REDSTONE_TUNNEL)) {
            return TunnelType.REDSTONE;
        }
        if (tunnelId.equals(P2PTunnelAttunement.FLUID_TUNNEL)) {
            return TunnelType.FLUID;
        }
        if (tunnelId.equals(P2PTunnelAttunement.ITEM_TUNNEL)) {
            return TunnelType.ITEM;
        }
        if (tunnelId.equals(P2PTunnelAttunement.LIGHT_TUNNEL)) {
            return TunnelType.LIGHT;
        }
        final String path = tunnelId.getPath();
        if (path.contains("eu_p2p") || path.contains("gteu")) {
            return TunnelType.GTEU_POWER;
        }
        if (path.contains("ic2")) {
            return TunnelType.IC2_POWER;
        }
        if (path.contains("rf_p2p")) {
            return TunnelType.RF_POWER;
        }
        return null;
    }
}
