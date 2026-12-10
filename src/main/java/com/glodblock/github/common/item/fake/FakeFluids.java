package com.glodblock.github.common.item.fake;
import ae2.api.stacks.AEFluidKey;
import ae2.api.stacks.GenericStack;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
/** Legacy GTLite fluid-packet API backed by Supergiant wrapped generic stacks. */
public final class FakeFluids {
    public static boolean isFluidFakeItem(ItemStack stack) {
        var wrapped = GenericStack.unwrapItemStack(stack);
        return wrapped != null && wrapped.what() instanceof AEFluidKey;
    }
    public static ItemStack packFluid2Packet(FluidStack stack) {
        return stack == null || stack.amount <= 0 ? ItemStack.EMPTY
            : GenericStack.wrapInItemStack(AEFluidKey.of(stack), stack.amount);
    }
}
