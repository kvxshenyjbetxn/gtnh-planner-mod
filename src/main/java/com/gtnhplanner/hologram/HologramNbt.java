package com.gtnhplanner.hologram;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import com.gtnhplanner.data.flowchart.Tasks;

/** Holograms to and from NBT, every string and list bounded on the way in. */
public final class HologramNbt {

    private HologramNbt() {}

    /** How item stacks go to NBT and back: the game's ({@link #GAME}), or a stand-in where there is no game. */
    public interface Items {

        NBTTagCompound write(ItemStack stack);

        /** The stack, or null for an item this pack lacks. */
        @Nullable
        ItemStack read(NBTTagCompound tag);
    }

    /** Vanilla's form plus the item's registry name; read back by name first, then by vanilla's id. */
    public static final Items GAME = new Items() {

        @Override
        public NBTTagCompound write(final ItemStack stack) {
            final NBTTagCompound tag = new NBTTagCompound();
            stack.writeToNBT(tag);
            final String name = Item.itemRegistry.getNameForObject(stack.getItem());
            if (name != null) tag.setString("RegistryName", name);
            return tag;
        }

        @Override
        @Nullable
        public ItemStack read(final NBTTagCompound tag) {
            ItemStack stack = null;
            if (tag.hasKey("RegistryName", 8)) {
                final Item item = (Item) Item.itemRegistry.getObject(tag.getString("RegistryName"));
                if (item == null) return null;
                stack = new ItemStack(item, 1, tag.getShort("Damage"));
                if (tag.hasKey("tag", 10)) stack.setTagCompound(
                    (NBTTagCompound) tag.getCompoundTag("tag")
                        .copy());
            } else {
                stack = ItemStack.loadItemStackFromNBT(tag);
            }
            if (stack != null) stack.stackSize = 1;
            return stack;
        }
    };

    static final int MAX_NAME = 256, MAX_LINK = 128;

    // region write

    public static NBTTagCompound write(final Hologram h, final Items items) {
        final NBTTagCompound t = new NBTTagCompound();
        t.setInteger("Dim", h.dim);
        t.setInteger("x", h.x);
        t.setInteger("y", h.y);
        t.setInteger("z", h.z);
        t.setString("Block", h.blockName == null ? "" : h.blockName);
        t.setInteger("Meta", h.blockMeta);
        t.setFloat("OffsetX", h.offsetX);
        t.setFloat("OffsetY", h.offsetY);
        t.setFloat("OffsetZ", h.offsetZ);
        if (h.face >= 2 && h.face <= 5) t.setByte("Face", (byte) h.face);
        if (!h.showLinks) t.setBoolean("NoLinks", true);
        if (h.tier != null && !h.tier.isEmpty()) t.setString("Tier", h.tier);
        if (h.count > 0) t.setInteger("Count", h.count);
        if (h.color != -1) t.setInteger("Color", h.color);
        if (h.opacity != 100) t.setByte("Opacity", (byte) h.opacity);
        if (h.link != null) {
            t.setString("Plan", h.link.plan());
            t.setString("Node", h.link.node());
        } else {
            t.setString("Title", h.title == null ? "" : h.title);
            final NBTTagList list = new NBTTagList();
            for (final Hologram.Recipe r : h.recipes) {
                final NBTTagCompound rt = new NBTTagCompound();
                rt.setString("Name", r.name == null ? "" : r.name);
                rt.setTag("In", stacks(r.inputs, items));
                rt.setTag("Out", stacks(r.outputs, items));
                list.appendTag(rt);
            }
            t.setTag("Recipes", list);
        }
        if (h.summary != null) t.setTag("Summary", write(h.summary, items));
        return t;
    }

    private static NBTTagList stacks(final ItemStack[] slots, final Items items) {
        final NBTTagList list = new NBTTagList();
        for (int i = 0; i < slots.length && i < Hologram.SLOTS; i++) {
            if (slots[i] == null) continue;
            final NBTTagCompound e = items.write(slots[i]);
            e.setByte("Slot", (byte) i);
            list.appendTag(e);
        }
        return list;
    }

    public static NBTTagCompound write(final Summary s, final Items items) {
        final NBTTagCompound t = new NBTTagCompound();
        t.setString("Name", s.name());
        t.setString("Tier", s.tier());
        t.setString("Count", s.countText());
        if (s.machine() != null) t.setTag("Machine", items.write(s.machine()));
        if (s.mainOutput() != null) t.setTag("Main", items.write(s.mainOutput()));
        t.setTag("In", rates(s.inputs(), items));
        t.setTag("Out", rates(s.outputs(), items));
        t.setTag("AllIn", rates(s.allInputs(), items));
        t.setTag("AllOut", rates(s.allOutputs(), items));
        t.setInteger("MoreIn", s.moreInputs());
        t.setInteger("MoreOut", s.moreOutputs());
        t.setDouble("Eu", s.euPerTick());
        t.setDouble("Made", s.madeEuPerTick());
        t.setInteger("Tone", s.tone());
        t.setBoolean("Gone", s.gone());
        return t;
    }

    private static NBTTagList rates(final List<Summary.Rate> rates, final Items items) {
        final NBTTagList list = new NBTTagList();
        for (final Summary.Rate r : rates) {
            final NBTTagCompound e = new NBTTagCompound();
            if (r.stack() != null) e.setTag("Item", items.write(r.stack()));
            if (r.fluid() != null) e.setString("Fluid", r.fluid());
            e.setString("Label", r.label() == null ? "" : r.label());
            e.setDouble("Rate", r.perSecond());
            list.appendTag(e);
        }
        return list;
    }

    // endregion

    // region read

    /** The hologram a tag holds, or null when it is not one (no coordinates). */
    @Nullable
    public static Hologram read(final NBTTagCompound t, final Items items) {
        if (!t.hasKey("x", 3) || !t.hasKey("y", 3) || !t.hasKey("z", 3)) return null;
        final Hologram h = new Hologram(t.getInteger("Dim"), t.getInteger("x"), t.getInteger("y"), t.getInteger("z"));
        h.blockName = bound(t.getString("Block"), MAX_NAME);
        h.blockMeta = t.getInteger("Meta");
        h.offsetX = Hologram.clampOffset(t.getFloat("OffsetX"));
        h.offsetY = Hologram.clampOffset(t.getFloat("OffsetY"));
        h.offsetZ = Hologram.clampOffset(t.getFloat("OffsetZ"));
        if (t.hasKey("Face")) {
            final int face = t.getByte("Face");
            h.face = face >= 2 && face <= 5 ? face : -1;
        }
        h.showLinks = !t.getBoolean("NoLinks");
        h.tier = bound(t.getString("Tier"), 8);
        h.count = Math.max(0, Math.min(1_000_000, t.getInteger("Count")));
        if (t.hasKey("Color", 3)) h.color = t.getInteger("Color") < 0 ? -1 : t.getInteger("Color") & 0xFFFFFF;
        if (t.hasKey("Opacity")) h.opacity = HologramColors.clampOpacity(t.getByte("Opacity"));
        if (t.hasKey("Plan", 8) && t.hasKey("Node", 8)) {
            h.link = new Tasks.Link(bound(t.getString("Plan"), MAX_LINK), bound(t.getString("Node"), MAX_LINK));
        } else {
            h.title = bound(t.getString("Title"), Hologram.MAX_TITLE);
            if (t.hasKey("Recipes", 9)) {
                final NBTTagList list = t.getTagList("Recipes", 10);
                for (int i = 0; i < Math.min(Hologram.MAX_RECIPES, list.tagCount()); i++) {
                    final NBTTagCompound rt = list.getCompoundTagAt(i);
                    final Hologram.Recipe r = new Hologram.Recipe();
                    r.name = bound(rt.getString("Name"), Hologram.MAX_RECIPE_NAME);
                    fill(r.inputs, rt.getTagList("In", 10), items);
                    fill(r.outputs, rt.getTagList("Out", 10), items);
                    h.recipes.add(r);
                }
            }
        }
        if (t.hasKey("Summary", 10)) h.summary = readSummary(t.getCompoundTag("Summary"), items);
        return h;
    }

    private static void fill(final ItemStack[] slots, final NBTTagList list, final Items items) {
        for (int i = 0; i < Math.min(Hologram.SLOTS, list.tagCount()); i++) {
            final NBTTagCompound e = list.getCompoundTagAt(i);
            final int slot = e.getByte("Slot") & 255;
            if (slot >= slots.length) continue;
            slots[slot] = items.read(e);
        }
    }

    public static Summary readSummary(final NBTTagCompound t, final Items items) {
        return new Summary(
            bound(t.getString("Name"), MAX_NAME),
            t.hasKey("Machine", 10) ? items.read(t.getCompoundTag("Machine")) : null,
            bound(t.getString("Tier"), 32),
            t.hasKey("Main", 10) ? items.read(t.getCompoundTag("Main")) : null,
            bound(t.getString("Count"), 32),
            readRates(t.getTagList("In", 10), items, Summary.MAX_RATES),
            readRates(t.getTagList("Out", 10), items, Summary.MAX_RATES),
            Math.max(0, t.getInteger("MoreIn")),
            Math.max(0, t.getInteger("MoreOut")),
            t.getDouble("Eu"),
            t.getDouble("Made"),
            t.getInteger("Tone"),
            t.getBoolean("Gone"),
            readRates(t.getTagList("AllIn", 10), items, Summary.MAX_RESOURCES),
            readRates(t.getTagList("AllOut", 10), items, Summary.MAX_RESOURCES));
    }

    private static List<Summary.Rate> readRates(final NBTTagList list, final Items items, final int max) {
        final List<Summary.Rate> out = new ArrayList<>();
        for (int i = 0; i < Math.min(max, list.tagCount()); i++) {
            final NBTTagCompound e = list.getCompoundTagAt(i);
            out.add(
                new Summary.Rate(
                    e.hasKey("Item", 10) ? items.read(e.getCompoundTag("Item")) : null,
                    e.hasKey("Fluid", 8) ? bound(e.getString("Fluid"), MAX_NAME) : null,
                    bound(e.getString("Label"), MAX_NAME),
                    e.getDouble("Rate")));
        }
        return out;
    }

    static String bound(final String s, final int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    // endregion
}
