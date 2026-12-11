package com.gtnhplanner.machines.game;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.machines.CatalystWear;
import com.gtnhplanner.machines.web.MachineControls;
import com.gtnhplanner.machines.web.MachineEffects;
import com.gtnhplanner.machines.web.NodeMath;
import com.gtnhplanner.machines.web.Web;

import gtPlusPlus.xmod.gregtech.api.enums.GregtechItemList;

public final class ChemicalPlantPorts {

    public static final RecipeProperty<ItemStack> CATALYST = RecipeProperty
        .<ItemStack>builder("gt.chemical_plant.catalyst", null)
        .build();

    private ChemicalPlantPorts() {}

    /** Run after normal ports have been aggregated. Appending keeps saved indexes on their original resources. */
    public static void refresh(final Node node) {
        if (!(node.properties.get(CATALYST) instanceof final ItemStack catalyst)) return;
        node.inputs.removeIf(p -> p.fromModel);
        node.outputs.removeIf(p -> p.fromModel);
        final Web.Recipe recipe = WebCards.recipe(node);
        if (recipe == null) return;
        final Web.Node build = WebCards.node(node, node.machineConfig, recipe);
        if (!"exxonmobil-chemical-plant".equals(build.machineHandlerId)) return;
        final NodeMath.Result run = NodeMath.compute(recipe, build);
        final var context = MachineEffects.context(run.effectiveRecipe(), build);
        final double amount = CatalystWear.perOperation(context.tier(MachineControls.PIPE) + 1,
            context.tier(MachineControls.COIL), (int) run.machineParallels());
        if (!(amount > 0)) return;
        node.inputs.add(port(catalyst.copy(), amount));
        node.outputs.add(port(GregtechItemList.EmptyCatalystCarrier.get(1), amount));
    }

    private static Port<ItemStack> port(final ItemStack item, final double amount) {
        item.stackSize = 1;
        final Port<ItemStack> p = new Port<>(RecipePropertyAPI.ITEM, item, 1f);
        p.setExactAmount(amount);
        p.fromModel = true;
        return p;
    }
}
