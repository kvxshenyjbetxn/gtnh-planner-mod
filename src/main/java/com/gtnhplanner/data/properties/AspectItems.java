package com.gtnhplanner.data.properties;

import javax.annotation.Nullable;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.gtnhplanner.ui.BoardText;

/** ARI has one display item. Only the stable channel id and Thaumcraft tag identify what flows. */
public final class AspectItems {

    private static final String ITEM = "aspectrecipeindex:aspect";
    private static final String CHANNEL = "PlannerChannel";
    private static final String PREFIX = "aspect:";

    private AspectItems() {}

    public enum Channel {

        ESSENTIA("essentia"),
        STORED("stored_vis"),
        NETWORK("network_vis");

        private final String id;

        Channel(String id) {
            this.id = id;
        }

        public String key(String tag) {
            return PREFIX + id + ":" + tag;
        }

        public void mark(ItemStack stack) {
            // Unmarked ARI tokens (including those dragged out of NEI) are essentia.
            if (this != ESSENTIA) stack.getTagCompound()
                .setString(CHANNEL, id);
        }
    }

    public static boolean isToken(ItemStack stack) {
        return stack.getItem() != null && stack.getItem() == Item.itemRegistry.getObject(ITEM);
    }

    public static boolean legacy(String key) {
        return key != null && key.startsWith(PREFIX)
            && key.length() > PREFIX.length()
            && key.indexOf(':', PREFIX.length()) < 0;
    }

    public static String tag(String key) {
        return key.substring(key.lastIndexOf(':') + 1);
    }

    @Nullable
    public static Channel channel(String key) {
        if (key == null || !key.startsWith(PREFIX) || key.endsWith(":")) return null;
        if (legacy(key)) return Channel.ESSENTIA;
        for (Channel channel : Channel.values()) if (key.equals(channel.key(tag(key)))) return channel;
        return null;
    }

    @Nullable
    public static String key(ItemStack stack) {
        if (!stack.hasTagCompound() || !isToken(stack)) return null;
        final String tag = stack.getTagCompound()
            .getString("Aspect");
        if (tag.isEmpty()) return null;
        final String id = stack.getTagCompound()
            .getString(CHANNEL);
        return id.isEmpty() ? Channel.ESSENTIA.key(tag) : PREFIX + id + ":" + tag;
    }

    /** Old item-based saves stored the display item's NBT without the planner's channel. */
    public static String legacyItemKey(ItemStack stack) {
        final NBTTagCompound nbt = (NBTTagCompound) stack.getTagCompound()
            .copy();
        nbt.removeTag(CHANNEL);
        return "item:" + ITEM + ":" + stack.getItemDamage() + nbt;
    }

    public static String displayName(ItemStack stack) {
        final String name = stack.getDisplayName();
        final Channel channel = channel(key(stack));
        if (channel == null) return name;
        return switch (channel) {
            case ESSENTIA -> BoardText.tr("aspect.essentia", name);
            case STORED -> BoardText.tr("aspect.stored", name);
            case NETWORK -> BoardText.tr("aspect.network", name);
        };
    }

    @Nullable
    public static ItemStack stack(String key) {
        final Channel channel = channel(key);
        if (channel == null || !(Item.itemRegistry.getObject(ITEM) instanceof Item item)) return null;
        final ItemStack stack = new ItemStack(item, 1, 1);
        final NBTTagCompound nbt = new NBTTagCompound();
        nbt.setString("Aspect", tag(key));
        stack.setTagCompound(nbt);
        channel.mark(stack);
        return stack;
    }
}
