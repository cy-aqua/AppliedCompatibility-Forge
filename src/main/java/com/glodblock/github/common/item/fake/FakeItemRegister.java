package com.glodblock.github.common.item.fake;
import ae2.api.stacks.AEFluidKey;
import ae2.api.stacks.GenericStack;
import net.minecraft.item.ItemStack;
public final class FakeItemRegister {
    public static Object getStack(ItemStack stack) {
        var wrapped = GenericStack.unwrapItemStack(stack);
        if (wrapped == null || !(wrapped.what() instanceof AEFluidKey fluid)
            || wrapped.amount() <= 0 || wrapped.amount() > Integer.MAX_VALUE) return null;
        return fluid.toStack((int) wrapped.amount());
    }
}
