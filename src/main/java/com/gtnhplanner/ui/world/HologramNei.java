package com.gtnhplanner.ui.world;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.lwjgl.input.Keyboard;

import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.hologram.HologramLayout;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.recipe.GuiCraftingRecipe;
import codechicken.nei.recipe.GuiUsageRecipe;

/**
 * NEI's recipe and usage keys on the icon of a hologram under the crosshair (what Factory Holograms does): with no
 * screen open, the key opens NEI's recipes for that item or fluid, or its uses. Everything is guarded: NEI is always in
 * the pack, but a build of it that lacks any of this just does nothing, and says so once.
 */
public final class HologramNei {

    private static boolean warned;

    private HologramNei() {}

    /** Called on a key event while no screen is open. */
    public static void onKey() {
        if (!Keyboard.getEventKeyState()) return;
        final HologramLayout.Elem icon = HologramOverlay.INSTANCE.hovered();
        if (icon == null || HologramOverlay.lookedAt() == null) return;
        final int key = Keyboard.getEventKey();
        if (key == Keyboard.KEY_NONE) return;
        try {
            if (key == recipeKey()) open(icon, false);
            else if (key == usageKey()) open(icon, true);
        } catch (final LinkageError | RuntimeException e) {
            warn(e);
        }
    }

    /** "R recipes · U uses" with the player's NEI keys, or null when there is nothing to press. */
    @Nullable
    public static String hint(final HologramLayout.Elem icon) {
        if (icon.stack() == null && icon.fluid() == null) return null;
        try {
            final int r = recipeKey(), u = usageKey();
            if (r == 0 && u == 0) return null;
            final StringBuilder b = new StringBuilder();
            if (r != 0) b.append(Keyboard.getKeyName(r))
                .append(" recipes");
            if (u != 0) b.append(b.length() > 0 ? " · " : "")
                .append(Keyboard.getKeyName(u))
                .append(" uses");
            return b.toString();
        } catch (final LinkageError | RuntimeException e) {
            warn(e);
            return null;
        }
    }

    /** "Aim at an icon: R recipes · U uses" with the player's NEI keys, or null when NEI's keys are not usable. */
    @Nullable
    public static String cardHint() {
        try {
            final int r = recipeKey(), u = usageKey();
            if (r == 0 && u == 0) return null;
            final StringBuilder b = new StringBuilder("Aim at an icon: ");
            if (r != 0) b.append(Keyboard.getKeyName(r))
                .append(" recipes");
            if (u != 0) b.append(r != 0 ? " · " : "")
                .append(Keyboard.getKeyName(u))
                .append(" uses");
            return b.toString();
        } catch (final LinkageError | RuntimeException e) {
            warn(e);
            return null;
        }
    }

    // NEI's own names for its keys (its options screen's "Recipe" and "Usage").
    private static int recipeKey() {
        return NEIClientConfig.isLoaded() ? NEIClientConfig.getKeyBinding("recipe.recipe") : 0;
    }

    private static int usageKey() {
        return NEIClientConfig.isLoaded() ? NEIClientConfig.getKeyBinding("recipe.usage") : 0;
    }

    private static void open(final HologramLayout.Elem icon, final boolean usage) {
        if (!NEIClientConfig.isLoaded() || Minecraft.getMinecraft().currentScreen != null) return;
        if (icon.stack() != null) {
            final ItemStack copy = icon.stack()
                .copy();
            copy.stackSize = 1;
            if (usage) GuiUsageRecipe.openRecipeGui("item", copy);
            else GuiCraftingRecipe.openRecipeGui("item", copy);
        } else if (icon.fluid() != null) {
            final Fluid f = FluidRegistry.getFluid(icon.fluid());
            if (f == null) return;
            final FluidStack fs = new FluidStack(f, 1000);
            if (usage) GuiUsageRecipe.openRecipeGui("liquid", fs);
            else GuiCraftingRecipe.openRecipeGui("liquid", fs);
        }
    }

    private static void warn(final Throwable e) {
        if (warned) return;
        warned = true;
        GtnhPlanner.LOG.warn("NEI's recipe keys are not available for holograms", e);
    }
}
