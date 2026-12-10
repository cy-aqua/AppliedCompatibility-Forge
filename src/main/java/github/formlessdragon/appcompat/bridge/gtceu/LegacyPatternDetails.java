package github.formlessdragon.appcompat.bridge.gtceu;

import ae2.api.crafting.IPatternDetails;
import ae2.api.crafting.PatternDetailsHelper;
import ae2.api.stacks.AEItemKey;
import ae2.api.stacks.GenericStack;
import ae2.crafting.pattern.AEProcessingPattern;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.util.item.AEItemStack;
import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import java.util.List;

/** GT processing hatches consume processing patterns; crafting-grid patterns are deliberately rejected. */
public final class LegacyPatternDetails implements ICraftingPatternDetails {
    private final AEProcessingPattern pattern;
    private int priority;
    public LegacyPatternDetails(AEProcessingPattern pattern) { this.pattern = pattern; }
    public static ICraftingPatternDetails decode(ItemStack stack, World world) {
        IPatternDetails decoded = PatternDetailsHelper.decodePattern(stack, world);
        if (!(decoded instanceof AEProcessingPattern processing)) return null;
        // Never silently discard unsupported resource types or overflow legacy ItemStack counts.
        if (!compatible(processing.getSparseInputs()) || !compatible(processing.getSparseOutputs())) return null;
        return new LegacyPatternDetails(processing);
    }
    private static boolean compatible(List<GenericStack> stacks) {
        for (var stack : stacks) if (stack != null && (!(stack.what() instanceof AEItemKey) && !(stack.what() instanceof ae2.api.stacks.AEFluidKey)
            || stack.amount() <= 0 || stack.amount() > Integer.MAX_VALUE)) return false;
        return true;
    }
    private static IAEItemStack[] convert(List<GenericStack> stacks) {
        var result = new IAEItemStack[stacks.size()];
        for (int i = 0; i < result.length; i++) {
            var stack = stacks.get(i);
            if (stack != null) result[i] = convert(stack);
        }
        return result;
    }
    private static IAEItemStack convert(GenericStack stack) {
        return stack.what() instanceof AEItemKey item ? AEItemStack.fromKey(item, stack.amount())
            : AEItemStack.fromItemStack(GenericStack.wrapInItemStack(stack));
    }
    @Override public boolean equals(Object other) {
        return other instanceof LegacyPatternDetails details && pattern.equals(details.pattern);
    }
    @Override public int hashCode() { return pattern.hashCode(); }
    public IPatternDetails unwrap() { return pattern; }
    public ItemStack getPattern() { return pattern.getDefinition().toStack(); }
    public boolean isValidItemForSlot(int slot, ItemStack stack, World world) {
        var inputs = getInputs();
        return slot >= 0 && slot < inputs.length && inputs[slot] != null && inputs[slot].isSameType(stack);
    }
    public boolean isCraftable() { return false; }
    public IAEItemStack[] getInputs() { return convert(pattern.getSparseInputs()); }
    public IAEItemStack[] getOutputs() { return convert(pattern.getSparseOutputs()); }
    public IAEItemStack[] getCondensedInputs() {
        var inputs = pattern.getInputs();
        var result = new IAEItemStack[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            var stack = inputs[i].possibleInputs()[0];
            result[i] = convert(new GenericStack(stack.what(), Math.multiplyExact(stack.amount(), inputs[i].getMultiplier())));
        }
        return result;
    }
    public IAEItemStack[] getCondensedOutputs() { return convert(pattern.getOutputs()); }
    public boolean canSubstitute() { return false; }
    public ItemStack getOutput(InventoryCrafting inventory, World world) { return getCondensedOutputs()[0].createItemStack(); }
    public int getPriority() { return priority; }
    public void setPriority(int priority) { this.priority = priority; }
}
