package com.gtnhplanner.data.properties;

import javax.annotation.Nullable;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** ARI uses one item for every aspect. Its Aspect tag is the resource, including on drawers and custom rates. */
public final class AspectItems {

    private static final String ITEM = "aspectrecipeindex:aspect";
    private static final String PREFIX = "aspect:";

    private AspectItems() {}

    public static boolean isToken(ItemStack stack) {
        return stack.getItem() != null && stack.getItem() == Item.itemRegistry.getObject(ITEM);
    }

    @Nullable
    public static String key(ItemStack stack) {
        if (!stack.hasTagCompound() || !isToken(stack)) return null;
        final String tag = stack.getTagCompound()
            .getString("Aspect");
        return tag.isEmpty() ? null : PREFIX + tag;
    }

    @Nullable
    public static ItemStack stack(String key) {
        if (!key.startsWith(PREFIX) || key.length() == PREFIX.length()
            || !(Item.itemRegistry.getObject(ITEM) instanceof Item item)) return null;
        final ItemStack stack = new ItemStack(item, 1, 1);
        final NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("Aspect", key.substring(PREFIX.length()));
        stack.setTagCompound(nbt);
        return stack;
    }
}
