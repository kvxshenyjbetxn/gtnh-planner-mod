package com.gtnhplanner.ui.canvas;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.flowchart.Port;

/** The colour the board's wires give a resource, for what draws wires of its own (the plan over the world). */
public final class WireColors {

    private WireColors() {}

    /**
     * The wire colour (opaque ARGB) of an item, else of a fluid by registry name, as the board's wires make it; 0 when
     * it is neither (or the fluid is unknown).
     */
    public static int of(@Nullable final ItemStack item, @Nullable final String fluid) {
        if (item != null && item.getItem() != null)
            return WireLayer.colorOf(new Port<>(RecipePropertyAPI.ITEM, item, 1f));
        if (fluid == null) return 0;
        final Fluid f = FluidRegistry.getFluid(fluid);
        return f == null ? 0 : WireLayer.colorOf(new Port<>(RecipePropertyAPI.FLUID, new FluidStack(f, 1000), 1f));
    }
}
