package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.crafting.IPatternDetails;
import ae2.api.crafting.PatternDetailsHelper;
import ae2.api.networking.crafting.ICraftingProvider;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.KeyCounter;
import appeng.api.networking.crafting.ICraftingMedium;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.crafting.ICraftingProviderHelper;
import appeng.api.storage.data.IAEItemStack;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/** Keeps the original legacy detail/medium pair, which GTLite uses by identity during push. */
public final class LegacyCraftingProvider implements ICraftingProvider {
    private final java.util.function.Supplier<net.minecraft.world.World> world;
    private final appeng.api.networking.crafting.ICraftingProvider provider;
    private final HashMap<IPatternDetails, Option> options = new HashMap<>();

    private record Option(ICraftingMedium medium, ICraftingPatternDetails details) {
    }

    public LegacyCraftingProvider(java.util.function.Supplier<net.minecraft.world.World> world,
                                  appeng.api.networking.crafting.ICraftingProvider provider) {
        this.world = world;
        this.provider = provider;
    }

    @Override
    public List<? extends IPatternDetails> getAvailablePatterns() {
        var result = new ArrayList<IPatternDetails>();
        options.clear();
        provider.provideCrafting(new ICraftingProviderHelper() {
            @Override
            public void addCraftingOption(ICraftingMedium medium, ICraftingPatternDetails details) {
                var pattern = PatternDetailsHelper.decodePattern(details.getPattern(), world.get());
                if (pattern != null && LegacyPatternDetails.decode(details.getPattern(), world.get()) != null) {
                    result.add(pattern);
                    options.put(pattern, new Option(medium, details));
                }
            }

            @Override
            public void setEmitable(IAEItemStack stack) {
            }
        });
        return List.copyOf(result);
    }

    @Override
    public boolean isBusy() {
        boolean busy = provider.isBusy();
        PatternDiagnostics.push(provider, "availability-busy=" + busy);
        return busy;
    }

    @Override
    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] holders, int multiplier) {
        var option = options.get(pattern);
        if (option == null || multiplier != 1 || option.medium().isBusy()) {
            PatternDiagnostics.push(provider, "unavailable-pattern-or-multiplier-or-busy");
            return false;
        }
        // Supergiant's CraftingCpuHelper.extractPatternInputs already puts the exact extracted amount
        // into holders; never multiply by multiplier again.
        var stacks = new ArrayList<ItemStack>();
        for (var holder : holders) {
            for (var entry : holder) {
                long amount = entry.getLongValue();
                if (amount == 0) {
                    continue;
                }
                if (amount < 0 || amount > Integer.MAX_VALUE) {
                    return false;
                }
                if (entry.getKey() instanceof AEItemKey key) {
                    stacks.add(key.toStack((int) amount));
                } else if (entry.getKey() instanceof ae2.api.stacks.AEFluidKey) {
                    stacks.add(ae2.api.stacks.GenericStack.wrapInItemStack(entry.getKey(), amount));
                } else {
                    return false;
                }
            }
        }
        var table = new InventoryCrafting(new Container() {
            @Override
            public boolean canInteractWith(EntityPlayer player) {
                return false;
            }
        }, Math.max(1, stacks.size()), 1);
        for (int i = 0; i < stacks.size(); i++) {
            table.setInventorySlotContents(i, stacks.get(i));
        }
        if (!option.medium().pushPattern(option.details(), table)) {
            PatternDiagnostics.push(option.medium(), "legacy-rejected");
            return false;
        }
        PatternDiagnostics.push(option.medium(), "accepted-before-holder-clear");
        for (var holder : holders) {
            holder.clear();
        }
        return true;
    }
}
