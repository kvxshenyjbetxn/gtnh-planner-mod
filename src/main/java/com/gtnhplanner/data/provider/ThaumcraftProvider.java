package com.gtnhplanner.data.provider;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.item.ItemStack;

import com.gtnewhorizons.aspectrecipeindex.common.items.ItemAspect;
import com.gtnewhorizons.aspectrecipeindex.nei.AlchemyRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.AspectCombinationHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.InfusionRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.ItemsContainingAspectHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.ResearchInfo;
import com.gtnewhorizons.aspectrecipeindex.nei.TemplateThaumHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.arcaneworkbench.ShapedArcaneRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.arcaneworkbench.ShapelessArcaneRecipeHandler;
import com.gtnewhorizons.aspectrecipeindex.nei.arcaneworkbench.WandRecipeHandler;
import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.RecipeHandlerAccess;
import com.gtnhplanner.data.Settings;
import com.gtnhplanner.data.effect.Effects;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.properties.AspectItems;
import com.gtnhplanner.data.properties.PropertyProvider;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.data.properties.SummaryProperty;

import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;
import thaumcraft.api.ThaumcraftApiHelper;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;
import thaumcraft.api.research.ResearchItem;

public class ThaumcraftProvider implements PropertyProvider {

    public static final RecipeProperty<int[]> VIS_COST = SummaryProperty.builder("thaumcraft.vis_cost", new int[6])
        .build();

    public static final RecipeProperty<Integer> INSTABILITY = RecipeProperty
        .<Integer>builder("thaumcraft.instability", 0)
        .build();

    public static final RecipeProperty<Integer> TOTAL_VIS = RecipeProperty.<Integer>builder("thaumcraft.total_vis", 0)
        .build();

    public static final RecipeProperty<String> RESEARCH_KEY = RecipeProperty
        .<String>builder("thaumcraft.research_key", "")
        .build();

    public static final RecipeProperty<Integer> NUM_COMPONENTS = RecipeProperty
        .<Integer>builder("thaumcraft.num_components", 0)
        .build();

    private static final String[] PRIMAL_TAGS = { "aer", "terra", "ignis", "aqua", "ordo", "perditio" };

    @Override
    public void register() {
        RecipePropertyAPI.registerExtractor(ItemsContainingAspectHandler.class, this);
        RecipePropertyAPI.registerExtractor(AspectCombinationHandler.class, this);
        RecipePropertyAPI.registerExtractor(ShapedArcaneRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(WandRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(ShapelessArcaneRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(AlchemyRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(InfusionRecipeHandler.class, this);

        MachineProfileRegistry.register(
            MachineProfile.builder("thaumcraft:arcane", "Arcane Workbench")
                .setting(Settings.MACHINES.def())
                .setting(Settings.VIS_PER_TICK.def())
                .setting(Settings.TICK_MODIFIER.def())
                .effect(
                    Effects.durationFromTotal(TOTAL_VIS, Settings.VIS_PER_TICK.key(), 1)
                        .amortizeCost(TOTAL_VIS)
                        .applyParallelism())
                .build());
        MachineProfileRegistry.register(
            MachineProfile.builder("thaumcraft:infusion", "Infusion Altar")
                .setting(Settings.MACHINES.def())
                .setting(Settings.TICK_MODIFIER.def())
                .effect(Effects.durationFromFormula((ctx, s) -> {
                    final int tv = ctx.getOrDefault(TOTAL_VIS, 0);
                    final int nc = ctx.getOrDefault(NUM_COMPONENTS, 0);
                    return tv * 10 + nc * 60;
                })
                    .amortizeCost(TOTAL_VIS)
                    .applyParallelism())
                .build());
    }

    @Override
    @Nullable
    public String getProfileId(final IRecipeHandler handler, final int recipeIndex) {
        if (!(handler instanceof TemplateRecipeHandler)) return null;
        final String overlay = handler.getOverlayIdentifier();
        if (overlay == null) return null;
        return switch (overlay) {
            case "thaumcraft.arcane.shaped", "thaumcraft.arcane.shapeless", "thaumcraft.wands", "thaumcraft.alchemy" -> "thaumcraft:arcane";
            case "thaumcraft.infusion" -> "thaumcraft:infusion";
            default -> null;
        };
    }

    @Override
    public boolean canCraft(final IRecipeHandler handler, final int recipeIndex) {
        final Entry entry = selected(handler, recipeIndex);
        return entry != null && entry.research.stream()
            .allMatch(this::researched);
    }

    boolean researched(final String key) {
        return ThaumcraftApiHelper.isResearchComplete(
            Minecraft.getMinecraft()
                .getSession()
                .getUsername(),
            key);
    }

    @Override
    @Nonnull
    public Map<RecipeProperty<?>, Object> extract(final Node node, final IRecipeHandler handler,
        final int recipeIndex) {
        final Entry entry = selected(handler, recipeIndex);
        if (entry == null) return PropertyProvider.super.extract(node, handler, recipeIndex);
        // Workbench shows the cost in extras, infusion among the ingredients. Neither is another material.
        extractSlots(node, handler, recipeIndex, AspectItems::isToken);
        final Map<RecipeProperty<?>, Object> props = new HashMap<>();
        final AspectItems.Channel channel = handler instanceof InfusionRecipeHandler
            || handler instanceof AlchemyRecipeHandler ? AspectItems.Channel.ESSENTIA : AspectItems.Channel.STORED;
        int total = 0;
        for (final Aspect aspect : entry.aspects.getAspects()) {
            if (aspect == null) continue;
            final int amount = entry.aspects.getAmount(aspect);
            if (amount <= 0) continue;
            final ItemStack token = new ItemStack(com.gtnewhorizons.aspectrecipeindex.ModItems.itemAspect, amount, 1);
            ItemAspect.setAspect(token, aspect);
            channel.mark(token);
            node.inputs.add(new Port<>(RecipePropertyAPI.ITEM, token, 1));
            total += amount;
        }
        props.put(VIS_COST, aspectListToPrimals(entry.aspects));
        props.put(TOTAL_VIS, total);
        props.put(RESEARCH_KEY, String.join(", ", entry.research));
        if (entry.components >= 0) props.put(NUM_COMPONENTS, entry.components);
        if (entry.instability > 0) props.put(INSTABILITY, entry.instability);
        return props;
    }

    private record Entry(AspectList aspects, List<String> research, int components, int instability) {}

    // ARI keeps its cached row classes protected and does not expose the prerequisite list.
    private static Field field(final String type, final String name) {
        try {
            final Field field = Class.forName(type, false, ThaumcraftProvider.class.getClassLoader())
                .getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (final ReflectiveOperationException e) {
            GtnhPlanner.LOG.warn("Cannot read ARI field {}.{}", type, name, e);
            return null;
        }
    }

    private static final String CACHED = TemplateThaumHandler.class.getName() + "$CachedThaumRecipe";
    private static final Field ASPECTS = field(CACHED, "aspects");
    private static final Field PREREQS = field(CACHED, "prereqs");
    private static final Field RESEARCH = field(ResearchInfo.class.getName(), "researchItem");
    private static final Field INFUSION_INSTABILITY = field(
        InfusionRecipeHandler.class.getName() + "$InfusionCachedRecipe",
        "instability");

    @Nullable
    private Entry selected(final IRecipeHandler handler, final int index) {
        if (!(handler instanceof final TemplateThaumHandler thaum) || getProfileId(handler, index) == null) return null;
        final var recipes = RecipeHandlerAccess.getArecipes(thaum);
        if (index < 0 || index >= recipes.size() || ASPECTS == null || PREREQS == null || RESEARCH == null) return null;
        final var row = recipes.get(index);
        if (!ASPECTS.getDeclaringClass().isInstance(row)) return null;
        final var result = row.getResult();
        if (result == null || result.item == null) return null;
        try {
            if (!(ASPECTS.get(row) instanceof final AspectList aspects) || !(PREREQS.get(row) instanceof final List<?> prereqs)) return null;
            final List<String> keys = new ArrayList<>();
            for (final Object prereq : prereqs) {
                if (!(prereq instanceof ResearchInfo) || !(RESEARCH.get(prereq) instanceof final ResearchItem research)
                    || research.key == null || research.key.isEmpty()) return null;
                keys.add(research.key);
            }
            if (!(handler instanceof InfusionRecipeHandler)) return new Entry(aspects, keys, -1, 0);
            if (INFUSION_INSTABILITY == null || !INFUSION_INSTABILITY.getDeclaringClass().isInstance(row)) return null;
            final var ingredients = row.getIngredients();
            if (ingredients == null) return null;
            int items = 0;
            for (final var slot : ingredients) {
                if (slot != null && slot.item != null
                    && !AspectItems.isToken(slot.item)) items++;
            }
            // The central item is present on the page, but is not a surrounding component.
            return items == 0 ? null : new Entry(aspects, keys, items - 1, INFUSION_INSTABILITY.getInt(row));
        } catch (final IllegalAccessException e) {
            GtnhPlanner.LOG.debug("Cannot read ARI recipe {} on {}", index, handler.getOverlayIdentifier(), e);
            return null;
        }
    }

    @Nonnull
    private static int[] aspectListToPrimals(final @Nullable AspectList aspects) {
        final int[] result = new int[6];
        if (aspects == null) return result;
        final Aspect[] aspectArray = aspects.getAspects();
        if (aspectArray == null) return result;
        for (final Aspect aspect : aspectArray) {
            if (aspect == null) continue;
            final String tag = aspect.getTag();
            if (tag == null) continue;
            for (int i = 0; i < 6; i++) {
                if (PRIMAL_TAGS[i].equals(tag)) {
                    result[i] = aspects.getAmount(aspect);
                    break;
                }
            }
        }
        return result;
    }

}
