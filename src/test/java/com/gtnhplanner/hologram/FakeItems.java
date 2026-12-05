package com.gtnhplanner.hologram;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** Item stacks without a game: the stack knows its name by identity; names starting "missing" read as null. */
final class FakeItems implements HologramNbt.Items {

    final Map<ItemStack, String> names = new IdentityHashMap<>();

    ItemStack stack(final String name) {
        final ItemStack s = new ItemStack((Item) null, 1, 0);
        names.put(s, name);
        return s;
    }

    String name(final ItemStack s) {
        return s == null ? null : names.get(s);
    }

    @Override
    public NBTTagCompound write(final ItemStack stack) {
        final NBTTagCompound t = new NBTTagCompound();
        t.setString("RegistryName", names.get(stack));
        return t;
    }

    @Override
    public ItemStack read(final NBTTagCompound tag) {
        final String n = tag.getString("RegistryName");
        if (n.startsWith("missing")) return null;
        return stack(n);
    }
}
