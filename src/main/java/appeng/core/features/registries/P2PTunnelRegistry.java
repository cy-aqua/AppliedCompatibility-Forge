package appeng.core.features.registries;

import net.minecraft.item.ItemStack;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Legacy P2P tunnel attunement registry.
 * <p>
 * The classic AE2 shipped this as a registry third-party mods could hook into: give it an item and it
 * reports which tunnel type the item attunes. Supergiant decides attunements through
 * {@code P2PTunnelAttunement}, so this shim keeps the shape (a mod-facing registry with a lookup map)
 * without pretending to drive the new attunement logic. GroovyScript and gtlitecore both reference the
 * class from their mixins, and its absence was a {@code target not found} warning on every start.
 */
public final class P2PTunnelRegistry {

    private static final P2PTunnelRegistry INSTANCE = new P2PTunnelRegistry();

    private final Map<ItemStack, String> attunements = new LinkedHashMap<>();

    private P2PTunnelRegistry() {
    }

    public static P2PTunnelRegistry getInstance() {
        return INSTANCE;
    }

    /** Classic signature kept for binary compatibility; the tunnel type is recorded by name. */
    public void addNewAttunement(ItemStack item, String tunnelType) {
        if (item == null || item.isEmpty() || tunnelType == null || tunnelType.isEmpty()) {
            return;
        }
        this.attunements.put(item.copy(), tunnelType);
    }

    public boolean isAttunable(ItemStack item) {
        return item != null && !item.isEmpty() && this.attunements.containsKey(item);
    }

    public String getTunnelType(ItemStack item) {
        return item == null || item.isEmpty() ? null : this.attunements.get(item);
    }

    public Map<ItemStack, String> getAttunements() {
        return Collections.unmodifiableMap(this.attunements);
    }
}
