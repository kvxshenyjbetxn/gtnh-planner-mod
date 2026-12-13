package com.gtnhplanner.library;

import java.util.UUID;
import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.google.gson.JsonObject;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.importer.game.FactoryFlowImport;
import com.gtnhplanner.ui.Resources;
import com.gtnhplanner.ui.card.CardDefaults;
import com.gtnhplanner.ui.card.CardModel;

/**
 * The game's side of writing a plan out as Factory Flow's project JSON ({@link PlanExport}): plan files, plan codes,
 * pictures and the cloud map's cached plans all go through it.
 */
public final class ExportWorld {

    private ExportWorld() {}

    /** A plan as Factory Flow's project JSON, for a plan file, a plan code or a picture to carry. */
    public static JsonObject write(final Graph g, final String title, final Function<UUID, Double> machines) {
        return PlanExport.project(g, title, new GameWorld(machines));
    }

    /**
     * The game's side of the export: Factory Flow's ids for its items and fluids, its machines and recipes; each card's
     * count from {@code machines}. A shared plan's mapping (cloud/map) writes through it too.
     */
    public static PlanExport.World world(final Function<UUID, Double> machines) {
        return new GameWorld(machines);
    }

    /**
     * The board's resource key for a Factory Flow item or fluid id ({@code kind} "fluid", else an item); null when this
     * game lacks it.
     */
    @Nullable
    public static String keyOf(final String kind, final String id) {
        if ("fluid".equals(kind)) {
            final FluidStack f = FactoryFlowImport.fluid(id);
            return f == null || f.getFluid() == null ? null
                : "fluid:" + f.getFluid()
                    .getName();
        }
        final ItemStack i = FactoryFlowImport.item(id);
        return i == null || i.getItem() == null ? null : CardDefaults.itemKey(i);
    }

    /** The game's side of the export: Factory Flow's ids for its items and fluids, and the board's numbers. */
    private record GameWorld(Function<UUID, Double> counts) implements PlanExport.World {

        @Override
        @Nullable
        public PlanExport.Res port(final Port<?> port) {
            final Object v = port.getValue();
            if (v instanceof final ItemStack item && item.getItem() != null) {
                return new PlanExport.Res("item", FactoryFlowImport.idOf(item), port.getDisplayName());
            }
            if (v instanceof final FluidStack fluid && fluid.getFluid() != null) {
                return new PlanExport.Res("fluid", FactoryFlowImport.idOf(fluid), fluid.getLocalizedName());
            }
            return null;
        }

        @Override
        @Nullable
        public PlanExport.Res resource(final String key) {
            if (Resources.isFluid(key)) {
                final FluidStack f = Resources.fluid(key);
                return f == null ? null : new PlanExport.Res("fluid", FactoryFlowImport.idOf(f), f.getLocalizedName());
            }
            final ItemStack i = Resources.item(key);
            return i == null ? null : new PlanExport.Res("item", FactoryFlowImport.idOf(i), Resources.name(key));
        }

        @Override
        public String machine(final Node node) {
            for (final ItemStack s : CardModel.catalystsOf(node)) {
                if (CardDefaults.matches(s, node.machineName)) return s.getDisplayName();
            }
            final java.util.List<ItemStack> all = CardModel.catalystsOf(node);
            return !all.isEmpty() ? all.get(0)
                .getDisplayName() : node.machineName;
        }

        @Override
        public double machines(final Node node) {
            final Double d = counts.apply(node.id);
            return d == null ? 0 : d;
        }

        @Override
        public String tier(final Node node) {
            final Object v = CardDefaults.setting(node.machineConfig, "voltage");
            final String t = v == null ? "" : v.toString();
            return t.isEmpty() || "OFF".equals(t) ? "LV" : t;
        }

        /** The rate key the player reads the board in, so the plan opens in it wherever it goes. */
        @Override
        public String rateUnit() {
            return com.gtnhplanner.importer.PlanView
                .word(com.gtnhplanner.ui.PlannerSettings.rateUnit(), com.gtnhplanner.ui.PlannerSettings.energyView());
        }

        @Override
        public boolean multiblock(final Node node) {
            final com.gtnhplanner.machines.web.NodeMath.Result r = com.gtnhplanner.machines.game.WebEffect
                .result(node, node.machineConfig);
            return r != null ? com.gtnhplanner.machines.web.Power.isMultiblock(r.effectiveRecipe())
                : PlanExport.World.super.multiblock(node);
        }

        @Override
        @Nullable
        public String handlerId(final Node node) {
            final com.gtnhplanner.machines.web.Web.Recipe recipe = com.gtnhplanner.machines.game.WebEffect.recipe(node);
            return recipe == null ? null : com.gtnhplanner.machines.game.WebCards.handlerId(node, recipe);
        }

        @Override
        @Nullable
        public com.gtnhplanner.machines.web.Web.Recipe gregtech(final Node node) {
            final com.gtnhplanner.machines.web.Web.Recipe recipe = com.gtnhplanner.machines.game.WebEffect.recipe(node);
            if (recipe == null) return null;
            final Integer circuit = circuit(node);
            if (circuit == null) return recipe;
            final com.gtnhplanner.machines.web.Web.Recipe copy = recipe.copy();
            copy.programmedCircuit = String.valueOf(circuit);
            return copy;
        }

        /** The programmed circuit the card's recipe needs (never a port: GregTech keeps it), or null. */
        @Nullable
        private static Integer circuit(final Node node) {
            final codechicken.nei.recipe.RecipeHandlerRef ref = com.gtnhplanner.nei.RecipeRefs.of(node.recipeId);
            if (ref == null) return null;
            try {
                for (final codechicken.nei.PositionedStack ps : ref.handler.getIngredientStacks(ref.recipeIndex)) {
                    if (ps == null || ps.item == null || ps.item.getItem() == null) continue;
                    final Integer c = com.gtnhplanner.importer.FfIds.circuitOf(FactoryFlowImport.idOf(ps.item));
                    if (c != null) return c;
                }
            } catch (final RuntimeException ignored) {
                // No ingredients to read: no circuit.
            }
            return null;
        }

        @Override
        @Nullable
        public JsonObject neiRecipe(final Node node) {
            if (node.isPower() || node.recipeId == null) return null;
            try {
                return node.recipeId.toJsonObject();
            } catch (final RuntimeException e) {
                return null;
            }
        }

        @Override
        @Nullable
        public PlanExport.Crop crop(final Node node) {
            final com.gtnhplanner.machines.CropsNh.Stats stats = com.gtnhplanner.machines.game.CropCards.stats(node);
            return stats != null && node.properties.get(
                com.gtnhplanner.machines.game.CropCards.CROP_ID) instanceof final String id && !id.isEmpty()
                    ? new PlanExport.Crop(id, stats)
                    : null;
        }

        @Override
        @Nullable
        public com.gtnhplanner.machines.Bees.Species bee(final Node node) {
            return com.gtnhplanner.machines.game.BeeCards.species(node);
        }
    }
}
