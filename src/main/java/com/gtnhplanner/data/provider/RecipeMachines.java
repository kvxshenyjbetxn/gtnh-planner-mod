package com.gtnhplanner.data.provider;

import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraftforge.oredict.OreDictionary;

import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.SettingDef;
import com.gtnhplanner.data.flowchart.CraftingReturns;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.machines.CommonRecipes;

import codechicken.nei.recipe.FurnaceRecipeHandler;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.ShapedRecipeHandler;
import codechicken.nei.recipe.ShapelessRecipeHandler;

/** Extra machines for ordinary NEI pages. A tab-wide catalyst alone cannot establish recipe support. */
public enum RecipeMachines {

    ASSEMBLER("ae2:molecular_assembler", "appliedenergistics2:tile.BlockMolecularAssembler", 0),
    CRAFTER("enderio:crafter", "EnderIO:blockCrafter", 0),
    OVEN("railcraft:steam_oven", "Railcraft:machine.alpha", 3),
    ELECTRIC("gc:electric_furnace", "GalacticraftCore:tile.machineTiered", 4),
    ARC("gc:arc_furnace", "GalacticraftCore:tile.machineTiered", 12),
    CINDER("twilightforest:cinder_furnace", "TwilightForest:tile.CinderFurnaceIdle", 0);

    static final RecipeProperty<Boolean> ARC_BONUS = RecipeProperty.builder("gc.arc_bonus", false)
        .build();
    static final RecipeProperty<Boolean> CINDER_BONUS = RecipeProperty.builder("tf.cinder_bonus", false)
        .build();
    private static final RecipeProperty<Boolean> SMELT = RecipeProperty.builder("minecraft.smelt", false)
        .build();

    final String profile;
    private final String item;
    private final int meta;

    RecipeMachines(final String profile, final String item, final int meta) {
        this.profile = profile;
        this.item = item;
        this.meta = meta;
    }

    private boolean is(final ItemStack stack) {
        return stack.getItemDamage() == meta && item.equals(Item.itemRegistry.getNameForObject(stack.getItem()));
    }

    public static boolean crafting(final IRecipeHandler handler) {
        return (handler.getClass() == ShapedRecipeHandler.class || handler.getClass() == ShapelessRecipeHandler.class)
            && "crafting".equals(handler.getOverlayIdentifier());
    }

    public static boolean furnace(final IRecipeHandler handler) {
        return handler.getClass() == FurnaceRecipeHandler.class && "smelting".equals(handler.getOverlayIdentifier());
    }

    public static boolean smelting(final Node node) {
        return node.properties.containsKey(SMELT);
    }

    public static void capture(final Node node, final IRecipeHandler handler) {
        if (furnace(handler)) {
            node.properties.put(SMELT, false);
            // Old cards can still have GT's extractor. Its 128 ticks belong to the GT machine alone.
            node.properties
                .put(com.gtnhplanner.api.RecipePropertyAPI.DURATION_TICKS, VanillaProvider.FURNACE_COOK_TICKS);
        }
    }

    /** Recheck the actual selected ingredient, including after restoring a saved pick. */
    public static void update(final Node node) {
        if (!node.properties.containsKey(SMELT)) return;
        node.properties.put(SMELT, false);
        node.properties.remove(ARC_BONUS);
        node.properties.remove(CINDER_BONUS);
        if (node.inputs.size() != 1 || node.outputs.size() != 1
            || !(node.inputs.get(0).getValue() instanceof final ItemStack input)
            || !(node.outputs.get(0).getValue() instanceof final ItemStack output)
            || input.stackSize != 1 || output.stackSize < 1) return;
        final ItemStack actual = FurnaceRecipes.smelting().getSmeltingResult(input);
        if (!ItemStack.areItemStacksEqual(actual, output)) return;
        node.properties.put(SMELT, true);
        node.properties.put(ARC_BONUS, CommonRecipes.arcBonus(input.getUnlocalizedName(), output.getUnlocalizedName()));
        for (final int id : OreDictionary.getOreIDs(input)) {
            final String ore = OreDictionary.getOreName(id);
            if (ore.startsWith("ore") || ore.equals("logWood")) {
                node.properties.put(CINDER_BONUS, true);
                break;
            }
        }
    }

    public static boolean supportsSelection(final Node node) {
        if (CRAFTER.profile.equals(node.machineConfig.profileId)) return CRAFTER.accepts(node);
        if (smelting(node) && !Boolean.TRUE.equals(node.properties.get(SMELT)))
            for (final RecipeMachines choice : values())
                if (choice.profile.equals(node.machineConfig.profileId)) return false;
        return true;
    }

    private boolean accepts(final Node node) {
        try {
            return acceptsRecipe(node);
        } catch (final RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    private boolean acceptsRecipe(final Node node) {
        return switch (this) {
            case ASSEMBLER -> CraftingReturns.standard(node);
            case CRAFTER -> CraftingReturns.matchesCrafter(node);
            // All four tiles query FurnaceRecipes. Arc doubling and cinder bonuses only affect yield.
            case OVEN, ELECTRIC, ARC, CINDER -> Boolean.TRUE.equals(node.properties.get(SMELT));
        };
    }

    public static void addChoices(final Node node, final IRecipeHandler handler, final List<ItemStack> out) {
        final boolean grid = crafting(handler);
        final boolean furnace = furnace(handler);
        if (!(handler instanceof ShapedRecipeHandler || handler instanceof FurnaceRecipeHandler)) return;
        for (final RecipeMachines choice : values()) {
            if (!grid && !furnace && !(handler instanceof FurnaceRecipeHandler) && choice == ASSEMBLER) continue;
            out.removeIf(choice::is);
            if (MachineProfileRegistry.get(choice.profile) == null || !(grid || furnace)) continue;
            final Item item = (Item) Item.itemRegistry.getObject(choice.item);
            if (item != null && choice.accepts(node)) out.add(new ItemStack(item, 1, choice.meta));
        }
        if (grid || furnace) {
            final Item base = (Item) Item.itemRegistry
                .getObject(grid ? "minecraft:crafting_table" : "minecraft:furnace");
            if (base != null) {
                out.removeIf(stack -> stack.getItem() == base);
                out.add(0, new ItemStack(base));
            }
        }
    }

    /** Return to the page's own profile off a special machine. Leave other handlers alone. */
    public static void choose(final Node node, final ItemStack machine, final boolean gt) {
        final boolean furnace = node.properties.containsKey(SMELT);
        if (!furnace && !CraftingReturns.standard(node)) return;
        String profile = furnace ? MachineProfileRegistry.defaultId() : "default";
        if (gt) profile = "gregtech:unified";
        else for (final RecipeMachines choice : values())
            if (choice.is(machine) && choice.accepts(node)) profile = choice.profile;
        final MachineProfile next = MachineProfileRegistry.get(profile);
        if (next == null || profile.equals(node.machineConfig.profileId)) return;
        node.machineConfig.profileId = profile;
        for (final SettingDef<?> setting : next.settings())
            node.machineConfig.settings.putIfAbsent(setting.key, setting.defaultValue);
    }
}
