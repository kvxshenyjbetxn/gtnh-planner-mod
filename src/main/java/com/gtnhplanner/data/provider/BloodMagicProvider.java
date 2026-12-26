package com.gtnhplanner.data.provider;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;

import com.gtnhplanner.api.RecipePropertyAPI;
import com.gtnhplanner.data.MachineProfile;
import com.gtnhplanner.data.MachineProfileRegistry;
import com.gtnhplanner.data.RecipeHandlerAccess;
import com.gtnhplanner.data.Settings;
import com.gtnhplanner.data.effect.EffectResult;
import com.gtnhplanner.data.effect.Effects;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.data.properties.PropertyProvider;
import com.gtnhplanner.data.properties.ReagentItems;
import com.gtnhplanner.data.properties.RecipeProperty;
import com.gtnhplanner.data.properties.SummaryProperty;

import WayofTime.alchemicalWizardry.api.alchemy.energy.ReagentRegistry;
import WayofTime.alchemicalWizardry.api.items.interfaces.IBloodOrb;
import WayofTime.alchemicalWizardry.client.nei.NEIAlchemyRecipeHandler;
import WayofTime.alchemicalWizardry.client.nei.NEIAlchemyRecipeHandler.CachedAlchemyRecipe;
import WayofTime.alchemicalWizardry.client.nei.NEIAltarRecipeHandler;
import WayofTime.alchemicalWizardry.client.nei.NEIAltarRecipeHandler.CachedAltarRecipe;
import WayofTime.alchemicalWizardry.client.nei.NEIBindingRitualHandler;
import WayofTime.alchemicalWizardry.client.nei.NEIBloodOrbShapedHandler;
import WayofTime.alchemicalWizardry.client.nei.NEIBloodOrbShapelessHandler;
import WayofTime.alchemicalWizardry.client.nei.NEICalcinatorHandler;
import WayofTime.alchemicalWizardry.client.nei.NEICalcinatorHandler.CachedReagentInfo;
import WayofTime.alchemicalWizardry.client.nei.NEIMeteorRecipeHandler;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.TemplateRecipeHandler;

public final class BloodMagicProvider implements PropertyProvider {

    private static final int TABLE_TICKS = 100;
    private static final int CALCINATOR_TICKS = 200;
    private static final int CALCINATOR_LP = 10 * CALCINATOR_TICKS;

    @Override
    public SlotRole otherSlot(final Node node, final IRecipeHandler handler, final int index,
        final PositionedStack slot) {
        return handler instanceof NEIAlchemyRecipeHandler ? SlotRole.RETAINED
            : PropertyProvider.super.otherSlot(node, handler, index, slot);
    }

    /** NEI cycles the pictured orb. Start on the lowest usable tier and keep the other choices. */
    @Override
    public void retain(final Node node, final PositionedStack slot) {
        if (slot == null || slot.items == null) return;
        final List<ItemStack> orbs = java.util.Arrays.stream(slot.items)
            .filter(s -> s != null && s.getItem() instanceof IBloodOrb)
            .sorted(java.util.Comparator.comparingInt(s -> ((IBloodOrb) s.getItem()).getOrbLevel()))
            .map(ItemStack::copy)
            .toList();
        if (orbs.isEmpty()) {
            PropertyProvider.super.retain(node, slot);
            return;
        }
        final ItemStack orb = orbs.getFirst()
            .copy();
        orb.stackSize = 0;
        final Port<ItemStack> port = new Port<>(RecipePropertyAPI.ITEM, orb, 1);
        if (orbs.size() > 1) port.setAlternatives(orbs);
        node.inputs.add(port);
    }

    public static final RecipeProperty<Integer> LP_AMOUNT = SummaryProperty.builder("bloodmagic.lp_amount", 0)
        .build();

    public static final RecipeProperty<Integer> LP_TIER = RecipeProperty.builder("bloodmagic.lp_tier", 0)
        .build();

    @Nullable
    private static Field ALTAR_LP;

    @Nullable
    private static Field ALTAR_TIER;

    @Nullable
    private static Field ALCHEMY_LP;

    @Override
    public void register() {
        RecipePropertyAPI.registerExtractor(NEIAlchemyRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(NEIAltarRecipeHandler.class, this);
        RecipePropertyAPI.registerExtractor(NEIBindingRitualHandler.class, this);
        RecipePropertyAPI.registerExtractor(NEIBloodOrbShapedHandler.class, this);
        RecipePropertyAPI.registerExtractor(NEIBloodOrbShapelessHandler.class, this);
        RecipePropertyAPI.registerExtractor(NEICalcinatorHandler.class, this);
        com.gtnhplanner.nei.RecipeRefs.byResult("alchemicalwizardry.calcinator", NEICalcinatorHandler::new);
        RecipePropertyAPI.registerExtractor(NEIMeteorRecipeHandler.class, this);

        try {
            ALTAR_LP = CachedAltarRecipe.class.getDeclaredField("lp_amount");
            ALTAR_LP.setAccessible(true);
            ALTAR_TIER = CachedAltarRecipe.class.getDeclaredField("tier");
            ALTAR_TIER.setAccessible(true);
            ALCHEMY_LP = CachedAlchemyRecipe.class.getDeclaredField("lp");
            ALCHEMY_LP.setAccessible(true);
        } catch (final Exception ignored) {}

        MachineProfileRegistry.register(
            MachineProfile.builder("bloodmagic:alchemy", "Alchemy Table")
                .setting(Settings.MACHINES.def())
                .effect((s, ctx) -> alchemy(ctx.getOrDefault(LP_AMOUNT, 0)))
                .build());
        MachineProfileRegistry.register(
            MachineProfile.builder("bloodmagic:calcinator", "Alchemic Calcinator")
                .setting(Settings.MACHINES.def())
                .effect((s, ctx) -> calcinator())
                .build());
        MachineProfileRegistry.register(
            MachineProfile.builder("bloodmagic:altar", "Blood Altar")
                .setting(Settings.MACHINES.def())
                .setting(Settings.LP_PER_TICK.def())
                .setting(Settings.TICK_MODIFIER.def())
                .effect(
                    Effects.durationFromTotal(LP_AMOUNT, Settings.LP_PER_TICK.key(), 20)
                        .amortizeCost(LP_AMOUNT)
                        .applyParallelism())
                .build());
    }

    @Override
    public boolean canCraft(final IRecipeHandler handler, final int recipeIndex) {
        return getProfileId(handler, recipeIndex) != null;
    }

    @Override
    @Nullable
    public String getProfileId(final IRecipeHandler handler, final int recipeIndex) {
        return switch (handler) {
            case NEIAlchemyRecipeHandler _ -> "bloodmagic:alchemy";
            case NEICalcinatorHandler _ -> "bloodmagic:calcinator";
            case NEIAltarRecipeHandler _, NEIBindingRitualHandler _,
                 NEIBloodOrbShapedHandler _, NEIBloodOrbShapelessHandler _,
                 NEIMeteorRecipeHandler _ -> "bloodmagic:altar";
            default -> null;
        };
    }

    @Override
    @Nonnull
    public Map<RecipeProperty<?>, Object> extract(final Node node, final IRecipeHandler handler,
        final int recipeIndex) {
        final Map<RecipeProperty<?>, Object> props = new HashMap<>(
            PropertyProvider.super.extract(node, handler, recipeIndex));
        if (!(handler instanceof final TemplateRecipeHandler trh)) return props;

        final List<TemplateRecipeHandler.CachedRecipe> recipes = RecipeHandlerAccess.getArecipes(trh);
        if (recipeIndex < 0 || recipeIndex >= recipes.size()) return props;

        final TemplateRecipeHandler.CachedRecipe cached = recipes.get(recipeIndex);

        if (cached instanceof final CachedAltarRecipe r) {
            final int lp = getIntField(ALTAR_LP, r);
            final int tier = getIntField(ALTAR_TIER, r);
            if (lp > 0) props.put(LP_AMOUNT, lp);
            if (tier > 0) props.put(LP_TIER, tier);
        } else if (cached instanceof final CachedAlchemyRecipe r) {
            node.machineConfig.profileId = "bloodmagic:alchemy";
            final int lp = getIntField(ALCHEMY_LP, r);
            if (lp > 0) props.put(LP_AMOUNT, lp);
            props.put(RecipePropertyAPI.DURATION_TICKS, TABLE_TICKS);
        } else if (cached instanceof final CachedReagentInfo r) {
            node.machineConfig.profileId = "bloodmagic:calcinator";
            // NEI presents the consumed item as its result and the reusable orb as its only ingredient.
            node.inputs.clear();
            node.outputs.clear();
            final ItemStack source = r.getResult().item;
            final String name = ReagentRegistry.getKeyForReagent(r.getReagent());
            addCalcination(node, source, name, r.getAmount());
            for (final var orb : r.getIngredients()) retain(node, orb);
            props.put(LP_AMOUNT, CALCINATOR_LP);
            props.put(RecipePropertyAPI.DURATION_TICKS, CALCINATOR_TICKS);
        }

        return props;
    }

    /** TEWritingTable advances once a tick. NEI's LP value already includes all 100 ticks. */
    static EffectResult alchemy(final int lp) {
        return new EffectResult(TABLE_TICKS, 0, 1).charge("LP", lp);
    }

    /** TEAlchemicCalcinator.tickProgress spends 10 LP per tick. */
    static EffectResult calcinator() {
        return new EffectResult(CALCINATOR_TICKS, 0, 1).charge("LP", CALCINATOR_LP);
    }

    static void addCalcination(final Node node, final ItemStack source, final String name, final int amount) {
        final ItemStack item = source.copy();
        item.stackSize = 1;
        node.inputs.add(new Port<>(RecipePropertyAPI.ITEM, item, 1));
        node.outputs.add(new Port<>(RecipePropertyAPI.ITEM, ReagentItems.display(source, name, amount), 1));
    }

    @Nullable
    public static ItemStack reagentIcon(final String key) {
        final String name = key.substring(ReagentItems.PREFIX.length());
        for (final var entry : ReagentRegistry.reagentList.entrySet()) {
            if (!entry.getKey()
                .equalsIgnoreCase(name)) continue;
            final ItemStack item = ReagentRegistry.getItemForReagent(entry.getValue());
            if (item != null) return ReagentItems.display(item, entry.getKey(), 1);
        }
        return null;
    }

    private static int getIntField(@Nullable final Field field, final Object instance) {
        if (field == null) return 0;
        try {
            return field.getInt(instance);
        } catch (final Exception ignored) {
            return 0;
        }
    }
}
