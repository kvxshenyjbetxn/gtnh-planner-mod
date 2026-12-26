package com.gtnhplanner.data.properties;

import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.data.Settings;
import com.gtnhplanner.data.flowchart.CraftingReturns;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.nei.NEIPlanConfig;

import codechicken.nei.NEIClientConfig;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;

public interface PropertyProvider {

    void register();

    enum SlotRole {
        INPUT,
        RETAINED,
        OUTPUT,
        DISPLAY
    }

    /** Extra slots describe different things on different pages. Explicit fuel overrides apply to ordinary extras. */
    default SlotRole otherSlot(final Node node, final IRecipeHandler handler, final int index,
        final PositionedStack slot) {
        if (NEIClientConfig.getSetting(NEIPlanConfig.ConfigBurnableOverride.KEY)
            .getIntValue(NEIPlanConfig.ConfigBurnableOverride.OFF) == NEIPlanConfig.ConfigBurnableOverride.ON)
            return switch (node.machineConfig.getString(Settings.BURNABLE_OVERRIDE.key())) {
            case "IN" -> SlotRole.INPUT;
            case "OUT" -> SlotRole.OUTPUT;
            default -> SlotRole.DISPLAY;
            };
        return handler instanceof codechicken.nei.recipe.FurnaceRecipeHandler ? SlotRole.DISPLAY : SlotRole.OUTPUT;
    }

    default Map<RecipeProperty<?>, Object> extract(final Node node, final IRecipeHandler handler,
        final int recipeIndex) {
        extractSlots(node, handler, recipeIndex, stack -> false);
        return Map.of();
    }

    /** Skip tokens whose cost the provider reads directly. Legacy layouts still see the original page. */
    default void extractSlots(final Node node, final IRecipeHandler handler, final int recipeIndex,
        final java.util.function.Predicate<net.minecraft.item.ItemStack> display) {
        final List<PositionedStack> ins = handler.getIngredientStacks(recipeIndex);
        final PositionedStack result = handler.getResultStack(recipeIndex);
        final List<PositionedStack> extras = handler.getOtherStacks(recipeIndex);
        node.genericSlots = true;
        CraftingReturns.capture(node, handler, result, ins);
        if (node.captureLegacySlots != null) node.captureLegacySlots.accept(NeiSlots.legacy(node, ins, result, extras));
        if (ins != null) for (final PositionedStack slot : ins)
            if (slot != null && slot.item != null && !display.test(slot.item)) NeiSlots.add(node.inputs, slot);
        NeiSlots.add(node.outputs, result);
        if (extras != null) for (final PositionedStack slot : extras) {
            if (slot == null || slot.item == null || display.test(slot.item)) continue;
            switch (otherSlot(node, handler, recipeIndex, slot)) {
                case INPUT -> NeiSlots.add(node.inputs, slot);
                case RETAINED -> retain(node, slot);
                case OUTPUT -> NeiSlots.add(node.outputs, slot);
                case DISPLAY -> {}
            }
        }
    }

    default void retain(final Node node, final PositionedStack slot) {
        if (slot == null || slot.item == null) return;
        final var copy = slot.item.copy();
        copy.stackSize = 0;
        node.inputs.add(new com.gtnhplanner.data.flowchart.Port<>(com.gtnhplanner.api.RecipePropertyAPI.ITEM, copy, 1));
    }

    @Nullable
    default String getProfileId(final IRecipeHandler handler, final int recipeIndex) {
        return null;
    }

    default boolean canCraft(final IRecipeHandler handler, final int recipeIndex) {
        return true;
    }

    /** Index in registry order, also used when restoring the selected provider for a recipe card. */
    static int firstCraftable(final List<PropertyProvider> candidates, final IRecipeHandler handler, final int index) {
        for (int i = 0; i < candidates.size(); i++) {
            final PropertyProvider candidate = candidates.get(i);
            try {
                if (candidate.canCraft(handler, index)) return i;
            } catch (final RuntimeException | LinkageError failure) {
                logFailure(candidate, handler, index, "check", failure);
            }
        }
        return -1;
    }

    static void logFailure(final PropertyProvider provider, final IRecipeHandler handler, final int index,
        final String action, final Throwable failure) {
        GtnhPlanner.LOG.warn(
            "Could not {} recipe {} on {} with {}",
            action,
            index,
            handler.getClass()
                .getName(),
            provider.getClass()
                .getName(),
            failure);
    }

    @Nonnull
    default String getExtractorName() {
        return getClass().getSimpleName();
    }
}
