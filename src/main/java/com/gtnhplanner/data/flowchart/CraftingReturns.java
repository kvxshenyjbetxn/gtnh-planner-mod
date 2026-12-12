package com.gtnhplanner.data.flowchart;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.oredict.OreDictionary;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.data.properties.ResourceProperty;

import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.ShapedRecipeHandler;

/** Forge container returns from the occupied squares of a normal crafting grid. */
public final class CraftingReturns {

    static final RecipeProperty<CraftingReturns> GRID = RecipeProperty
        .<CraftingReturns>builder("crafting.container_returns", null)
        .build();

    record Square(ItemStack original, List<ItemStack> choices) {}

    private final List<Square> squares;
    private final ResourceProperty<ItemStack> items;
    private List<Port<?>> displayed;

    CraftingReturns(final List<Square> squares, final ResourceProperty<ItemStack> items) {
        this.squares = squares;
        this.items = items;
    }

    public static void capture(final Node node, final IRecipeHandler handler, final PositionedStack result,
        final List<PositionedStack> ingredients) {
        if (result == null || result.item == null || result.item.getItem() == null) return;
        final CraftingReturns grid = read(handler, ingredients);
        if (grid != null) node.properties.put(GRID, grid);
    }

    @Nullable
    private static CraftingReturns read(final IRecipeHandler handler, final List<PositionedStack> ingredients) {
        final String name = handler.getClass()
            .getName();
        final boolean grid = handler instanceof ShapedRecipeHandler && "crafting".equals(handler.getOverlayIdentifier())
            || name.equals("appeng.integration.modules.NEIHelpers.NEIAEShapedRecipeHandler")
            || name.equals("appeng.integration.modules.NEIHelpers.NEIAEShapelessRecipeHandler");
        if (!grid || ingredients == null || ingredients.isEmpty() || ingredients.size() > 9) return null;
        final List<Square> squares = new ArrayList<>();
        final boolean[] occupied = new boolean[9];
        for (final PositionedStack slot : ingredients) {
            if (slot == null || slot.item == null || slot.item.getItem() == null || slot.item.stackSize <= 0)
                return null;
            final int x = slot.relx - 25, y = slot.rely - 6;
            if (x < 0 || y < 0 || x > 36 || y > 36 || x % 18 != 0 || y % 18 != 0) return null;
            final int index = x / 18 + 3 * (y / 18);
            if (occupied[index]) return null;
            occupied[index] = true;
            squares
                .add(new Square(slot.item.copy(), slot.items == null ? List.of() : Arrays.asList(slot.items.clone())));
        }
        return new CraftingReturns(squares, RecipePropertyAPI.ITEM);
    }

    void update(final Node node) {
        if (displayed == null) displayed = List.copyOf(node.outputs);
        final List<Port<?>> returns = new ArrayList<>();
        for (final Square square : squares) {
            final ItemStack used = selected(square, node).copy();
            used.stackSize = 1;
            if (!used.getItem()
                .hasContainerItem(used)) continue;
            final ItemStack returned = used.getItem()
                .getContainerItem(used);
            if (returned == null || returned.getItem() == null
                || returned.stackSize <= 0
                || returned.isItemStackDamageable() && returned.getItemDamage() > returned.getMaxDamage()) continue;
            final ItemStack total = returned.copy();
            total.stackSize = (int) Math.min(Integer.MAX_VALUE, (long) total.stackSize * square.original.stackSize);
            returns.add(new Port<>(items, total, 1f));
        }
        Node.deduplicate(returns, true);
        node.outputs.clear();
        node.outputs.addAll(displayed);
        for (final Port<?> returned : returns) {
            int at = 0;
            while (at < displayed.size() && !displayed.get(at)
                .same(returned)) at++;
            if (at == displayed.size()) node.outputs.add(returned);
            else if (returned.getAmount() > displayed.get(at)
                .getAmount()) node.outputs.set(at, returned);
        }
    }

    private ItemStack selected(final Square square, final Node node) {
        // Several squares may have folded into one ore-dictionary port. An unchanged square still
        // uses its own ingredient. A picked alternative applies only to squares which accept it.
        for (final int index : node.inputPicks.keySet()) {
            if (index < 0 || index >= node.inputs.size()) continue;
            final Port<?> input = node.inputs.get(index);
            if (!(input.own() instanceof final ItemStack own) || !(input.getValue() instanceof final ItemStack pick)
                || !items.canConnect(own, square.original)) continue;
            for (final ItemStack choice : square.choices) {
                if (choice != null && choice.getItem() == pick.getItem()
                    && (choice.getItemDamage() == OreDictionary.WILDCARD_VALUE || choice.isItemEqual(pick))
                    && ItemStack.areItemStackTagsEqual(choice, pick)) return pick;
            }
        }
        return square.original;
    }
}
