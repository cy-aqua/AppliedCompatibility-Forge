package github.formlessdragon.appcompat.bridge.gtceu;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
/** Item identity uses a safe vanilla Count; the quantity has its own long field. */
public final class LegacyItemSlots {
    private LegacyItemSlots() {}
    public static NBTTagCompound write(ItemStack identity, long amount) {
        ItemStack marker = identity.copy();
        marker.setCount(1);
        NBTTagCompound tag = marker.serializeNBT();
        tag.setLong("AppCompatAmount", amount);
        return tag;
    }
    public static ItemStack read(NBTTagCompound tag) {
        if (tag == null) return ItemStack.EMPTY;
        NBTTagCompound copy = tag.copy();
        long amount = amount(tag);
        copy.setByte("Count", (byte)1);
        ItemStack stack = new ItemStack(copy);
        stack.setCount((int)Math.min(Math.max(0, amount), Integer.MAX_VALUE));
        return stack;
    }
    public static long amount(NBTTagCompound tag) {
        return tag.hasKey("AppCompatAmount", 99) ? Math.max(0, tag.getLong("AppCompatAmount"))
            : Math.max(0, tag.getInteger("Count"));
    }
}
