package com.gtnhplanner.data.properties;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraftforge.fluids.FluidStack;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.Settings;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.PortLayout;
import com.gtnhplanner.nei.NEIPlanConfig;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.StackInfo;

final class NeiSlots {

    private NeiSlots() {}

    static void add(final List<Port<?>> into, final PositionedStack slot) {
        if (slot == null || slot.item == null) return;
        final float chance = slot.getChance() / (float) PositionedStack.CHANCE_FULL;
        // The 2.9 betas used GT's display marker. Later NEI writes its own and a long Count.
        // getFluid alone also recognizes filled containers, which remain items in a recipe.
        final NBTTagCompound tag = StackInfo.itemStackToNBT(slot.item);
        if (tag != null && (tag.hasKey("gtFluidName") || tag.hasKey("neiFluidName"))) {
            final FluidStack fluid = StackInfo.getFluid(slot.item);
            final long litres = tag.getLong("Count");
            if (fluid == null || litres <= 0) return;
            final FluidStack copy = fluid.copy();
            copy.amount = (int) Math.min(litres, Integer.MAX_VALUE);
            final Port<FluidStack> p = new Port<>(RecipePropertyAPI.FLUID, copy, chance);
            p.setExactAmount(litres);
            into.add(p);
        } else if (slot.item.stackSize > 0) into.add(new Port<>(RecipePropertyAPI.ITEM, slot.item.copy(), chance));
    }

    /** Indexes from older generic pages, whose saved ports stored only type and chance. */
    static PortLayout legacy(final Node n, final List<PositionedStack> ins, final PositionedStack result,
        final List<PositionedStack> extras) {
        final boolean override = extras != null && !extras.isEmpty()
            && NEIClientConfig.getSetting(NEIPlanConfig.ConfigBurnableOverride.KEY)
                .getIntValue(NEIPlanConfig.ConfigBurnableOverride.OFF) == NEIPlanConfig.ConfigBurnableOverride.ON;
        return legacy(
            ins,
            result,
            extras,
            override ? n.machineConfig.getString(Settings.BURNABLE_OVERRIDE.key()) : null);
    }

    static PortLayout legacy(final List<PositionedStack> ins, final PositionedStack result,
        final List<PositionedStack> extras, final String override) {
        final List<Port<?>> inputs = new ArrayList<>(), outputs = new ArrayList<>();
        if (ins != null) for (final PositionedStack slot : ins) {
            if (slot == null || slot.item == null || slot.item.stackSize <= 0) continue;
            inputs.add(new Port<>(RecipePropertyAPI.ITEM, slot.item.copy(), 1));
        }
        if (result != null && result.item != null)
            outputs.add(new Port<>(RecipePropertyAPI.ITEM, result.item.copy(), 1));
        if (extras != null) for (final PositionedStack slot : extras) {
            if (slot == null || slot.item == null) continue;
            final String side = override != null ? override
                : TileEntityFurnace.getItemBurnTime(slot.item) <= 0 ? "OUT" : "OFF";
            if ("IN".equals(side) || "OUT".equals(side))
                ("IN".equals(side) ? inputs : outputs).add(new Port<>(RecipePropertyAPI.ITEM, slot.item.copy(), 1));
        }
        // Old pages folded every aspect into one input, including extras forced to IN.
        // Keep that index, but only a cost for one distinct aspect can inherit its attachments.
        ItemStack first = null;
        for (final var it = inputs.iterator(); it.hasNext();) {
            if (!(it.next()
                .getValue() instanceof ItemStack stack) || !AspectItems.isToken(stack)) continue;
            if (first == null) first = stack;
            else {
                if (!Objects.equals(AspectItems.key(first), AspectItems.key(stack))) first.setTagCompound(null);
                it.remove();
            }
        }
        final PortLayout layout = PortLayout.aggregated(inputs, outputs);
        // These saves predate channels. A single ARI tag follows the recipe's current delivery method.
        if (first == null || AspectItems.key(first) == null) return layout;
        return new PortLayout(
            layout.inputs()
                .stream()
                .map(key -> key.startsWith("aspect:") ? "aspect:" + AspectItems.tag(key) : key)
                .toList(),
            layout.outputs());
    }
}
