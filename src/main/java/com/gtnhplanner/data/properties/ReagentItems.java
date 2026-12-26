package com.gtnhplanner.data.properties;

import java.util.Locale;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

/** A Calcinator's reagent uses the source item's picture but has its own wire and drawer identity. */
public final class ReagentItems {

    public static final String PREFIX = "bloodmagic:reagent:";
    private static final String TAG = "GtnhPlannerReagent";

    private ReagentItems() {}

    public static ItemStack display(final ItemStack source, final String name, final int amount) {
        final ItemStack display = source.copy();
        display.stackSize = amount;
        if (!display.hasTagCompound()) display.setTagCompound(new NBTTagCompound());
        display.getTagCompound()
            .setString(TAG, name.toLowerCase(Locale.ROOT));
        display.setStackDisplayName("Reagent: " + name);
        return display;
    }

    @Nullable
    public static String key(final ItemStack stack) {
        if (!stack.hasTagCompound() || !stack.getTagCompound()
            .hasKey(TAG)) return null;
        return PREFIX + stack.getTagCompound()
            .getString(TAG);
    }
}
