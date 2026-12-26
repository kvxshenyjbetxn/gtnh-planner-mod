package com.gtnhplanner.data.provider;

import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.effect.EffectResult;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.flowchart.PortLayout;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.power.sources.Endgame;

/** Read the full material lists separately from GT's display stacks. Counts are per cycle. */
final class EyeOfHarmonyPorts {

    static final String PROFILE = "tectech:eye-of-harmony";

    private EyeOfHarmonyPorts() {}

    static void start(final Node node, final ItemStack trigger, final FluidStack hydrogen, final long hydrogenAmount,
        final FluidStack helium, final long heliumAmount) {
        if (node.captureLegacySlots != null)
            node.captureLegacySlots.accept(PortLayout.aggregated(node.inputs, node.outputs));
        node.inputs.clear();
        node.outputs.clear();
        node.genericSlots = true;
        node.machineConfig.profileId = PROFILE;
        node.inputs.add(item(trigger, 0, 1));
        node.inputs.add(fluid(hydrogen, hydrogenAmount, 1));
        node.inputs.add(fluid(helium, heliumAmount, 1));
    }

    static Port<ItemStack> item(final ItemStack original, final long amount, final float chance) {
        final ItemStack stack = original.copy();
        stack.stackSize = Math.toIntExact(Math.min(Integer.MAX_VALUE, amount));
        final Port<ItemStack> port = new Port<>(RecipePropertyAPI.ITEM, stack, chance);
        if (amount != stack.stackSize) port.setExactAmount(amount);
        return port;
    }

    static Port<FluidStack> fluid(final FluidStack original, final long amount, final float chance) {
        final FluidStack stack = original.copy();
        stack.amount = Math.toIntExact(Math.min(Integer.MAX_VALUE, amount));
        final Port<FluidStack> port = new Port<>(RecipePropertyAPI.FLUID, stack, chance);
        if (amount != stack.amount) port.setExactAmount(amount);
        return port;
    }

    static void cycle(final Map<RecipeProperty<?>, Object> props, final long ticks, final long input,
        final long output) {
        props.put(RecipePropertyAPI.DURATION_TICKS, Math.toIntExact(ticks));
        final double draw = -Endgame.eyeNetEuPerTick(input, output, ticks);
        props.put(GTKeys.EU_PER_TICK, Math.round(draw));
        props.put(GTKeys.TOTAL_EU, Math.round(draw * ticks));
    }

    static EffectResult effect(final int ticks, final long totalEu) {
        return new EffectResult(ticks, 0, 1).exact(ticks, totalEu / (double) ticks);
    }
}
