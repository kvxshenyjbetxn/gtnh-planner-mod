package com.gtnhplanner.nei;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.annotation.Nullable;

import codechicken.nei.ItemList;
import codechicken.nei.recipe.Recipe;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.TemplateRecipeHandler;

/**
 * A card's recipe found again from its saved id. NEI finds most by searching for the recipe's result; a recipe page
 * that has no result in that sense (CropsNH's Crops page) registers a lookup of its own here, tried when NEI's finds
 * nothing.
 */
public final class RecipeRefs {

    private static final List<Function<Recipe.RecipeId, RecipeHandlerRef>> FALLBACKS = new CopyOnWriteArrayList<>();

    private static final Map<Recipe.RecipeId, Optional<RecipeHandlerRef>> CACHE = new ConcurrentHashMap<>();

    private static final Map<String, Supplier<? extends TemplateRecipeHandler>> BY_RESULT = new ConcurrentHashMap<>();

    private RecipeRefs() {}

    /** NEI compares only ingredients on these pages. All Calcinator rows have the same orbs. */
    public static void byResult(final String handlerName, final Supplier<? extends TemplateRecipeHandler> create) {
        BY_RESULT.put(handlerName, create);
    }

    public static boolean same(final Recipe.RecipeId a, @Nullable final Recipe.RecipeId b) {
        if (b == null || !a.equals(b)) return false;
        final String name = HandlerIndex.handlerNameOf(a);
        return name == null || !BY_RESULT.containsKey(name)
            || net.minecraft.item.ItemStack.areItemStacksEqual(a.getResult(), b.getResult());
    }

    public static void addFallback(final Function<Recipe.RecipeId, RecipeHandlerRef> lookup) {
        FALLBACKS.add(lookup);
    }

    @Nullable
    public static RecipeHandlerRef of(@Nullable final Recipe.RecipeId id) {
        if (id == null) return null;
        // Resolve before both ingredient-keyed caches, including RecipeHandlerRef.of(id).
        final String name = HandlerIndex.handlerNameOf(id);
        final var create = name == null ? null : BY_RESULT.get(name);
        if (create != null) {
            if (id.getResult() == null) return null;
            final var handler = create.get();
            handler.loadCraftingRecipes(id.getResult());
            return handler.numRecipes() == 0 ? null : RecipeHandlerRef.of(handler, 0);
        }
        final Optional<RecipeHandlerRef> cached = CACHE.get(id);
        if (cached != null) return cached.orElse(null);
        final RecipeHandlerRef found = resolve(id);
        if (found != null) CACHE.put(id, Optional.of(found));
        else if (ItemList.loadFinished) CACHE.put(id, Optional.empty());
        return found;
    }

    public static void clearCache() {
        CACHE.clear();
    }

    @Nullable
    private static RecipeHandlerRef resolve(final Recipe.RecipeId id) {
        final RecipeHandlerRef ref = RecipeHandlerRef.of(id);
        if (ref != null) return ref;
        for (final Function<Recipe.RecipeId, RecipeHandlerRef> f : FALLBACKS) {
            try {
                final RecipeHandlerRef found = f.apply(id);
                if (found != null) return found;
            } catch (final RuntimeException | LinkageError ignored) {}
        }
        return null;
    }
}
