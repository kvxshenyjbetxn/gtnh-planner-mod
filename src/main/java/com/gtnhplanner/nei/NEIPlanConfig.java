package com.gtnhplanner.nei;

import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.gtnhplanner.Compat;
import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.Tags;

import codechicken.nei.KeyManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.NEIClientUtils;
import codechicken.nei.api.API;
import codechicken.nei.api.IConfigureNEI;
import codechicken.nei.config.OptionCycled;
import codechicken.nei.config.OptionIntegerField;
import codechicken.nei.guihook.GuiContainerManager;
import codechicken.nei.recipe.GuiOverlayButton;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.GuiRecipeButton;
import codechicken.nei.recipe.GuiRecipeButton.UpdateRecipeButtonsEvent;
import codechicken.nei.recipe.IRecipeHandler;
import codechicken.nei.recipe.RecipeHandlerRef;
import codechicken.nei.recipe.RecipeInfo;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public class NEIPlanConfig implements IConfigureNEI {

    public static class ConfigItemColumns {

        public static String KEY = "gtnhplanner.item_columns";
        public static int min = 6;
        public static int max = Integer.MAX_VALUE;
        public static int defVal = 9;
    }

    public static class ConfigBurnableOverride {

        public static String KEY = "gtnhplanner.burnable_override";
        public static int OFF = 0;
        public static int ON = 1;
    }

    // Beta 1 stores the whole shortcut, including any custom modifiers. Later NEI versions register
    // only the base key with Minecraft, so the board has to supply the modifiers itself.
    private static final boolean BASE_KEYS = usesBaseKeys();

    private static boolean usesBaseKeys() {
        try {
            KeyManager.class.getMethod("getKeyCode", String.class);
            return true;
        } catch (final NoSuchMethodException ignored) {
            return false;
        }
    }

    public enum HistoryKey {

        UNDO("gtnhplanner.undo", Keyboard.KEY_Z, NEIClientUtils.CTRL_HASH),
        REDO("gtnhplanner.redo", Keyboard.KEY_Z, NEIClientUtils.CTRL_HASH | NEIClientUtils.SHIFT_HASH),
        REDO_ALT("gtnhplanner.redo_alt", Keyboard.KEY_Y, NEIClientUtils.CTRL_HASH);

        private final String binding;
        private final int defaultKey;
        private final int modifiers;

        HistoryKey(final String binding, final int defaultKey, final int modifiers) {
            this.binding = binding;
            this.defaultKey = defaultKey;
            this.modifiers = modifiers;
        }

        public boolean matches(final int press) {
            return matches(press, NEIClientConfig.getKeyBinding(binding), BASE_KEYS);
        }

        boolean matches(final int press, final int configured, final boolean baseKeys) {
            return configured > 0 && press == (baseKeys ? configured | modifiers : configured);
        }

        public static int modifier(final int keyCode, final boolean mac) {
            return switch (keyCode) {
                case Keyboard.KEY_LCONTROL, Keyboard.KEY_RCONTROL -> mac ? 0 : NEIClientUtils.CTRL_HASH;
                case Keyboard.KEY_LMETA, Keyboard.KEY_RMETA -> mac ? NEIClientUtils.CTRL_HASH : 0;
                case Keyboard.KEY_LSHIFT, Keyboard.KEY_RSHIFT -> NEIClientUtils.SHIFT_HASH;
                case Keyboard.KEY_LMENU, Keyboard.KEY_RMENU -> NEIClientUtils.ALT_HASH;
                default -> 0;
            };
        }
    }

    private static final PlanOverlayHandler HANDLER = new PlanOverlayHandler();

    @Override
    public void loadConfig() {
        // First in line, so an item dropped from NEI's list reaches the board before ModularUI's own handler.
        codechicken.nei.api.GuiInfo.guiHandlers.addFirst(new FlowchartGuiHandler());
        // The hologram editor's ghost slots take items dragged from NEI's list.
        codechicken.nei.api.GuiInfo.guiHandlers.add(new HologramNeiBrowser.Handler());
        // NEI's layout beside the board is FlowchartLayoutStyle, for the board alone (LayoutManagerMixin): it no
        // longer takes the place of NEI's own layout on every screen.
        MinecraftForge.EVENT_BUS.register(this);
        // The plan button's menus: first for clicks and keys while one is open, drawn over everything NEI draws.
        GuiContainerManager.inputHandlers.addFirst(PlannerItemClicks.INSTANCE);
        GuiContainerManager.inputHandlers.addFirst(PlanMenu.INSTANCE);
        GuiContainerManager.addDrawHandler(PlanMenu.INSTANCE);
        GuiContainerManager.addObjectHandler(PlanMenu.INSTANCE);
        API.addOption(new OptionCycled(ConfigBurnableOverride.KEY, 2) {

            public boolean onClick(int button) {
                if (!super.onClick(button)) {
                    return false;
                } else {
                    Compat.init();
                    return true;
                }
            }
        });
        // The Tank tab: empty until the planner arms a lookup from a card's port.
        final TankRecipeHandler tank = new TankRecipeHandler();
        API.registerRecipeHandler(tank);
        API.registerUsageHandler(tank);
        final GeneratorRecipeHandler generators = new GeneratorRecipeHandler();
        API.registerRecipeHandler(generators);
        API.registerUsageHandler(generators);
        for (final HistoryKey key : HistoryKey.values()) API.addHashBind(key.binding, key.defaultKey | key.modifiers);

        API.addOption(new OptionIntegerField(ConfigItemColumns.KEY, ConfigItemColumns.min, ConfigItemColumns.max));
    }

    @SubscribeEvent
    public void onPreButtonUpdate(final UpdateRecipeButtonsEvent.Pre event) {
        final GuiRecipe<?> gui = (GuiRecipe<?>) event.gui;
        if (!com.gtnhplanner.ui.Planner.isPlanner(gui.firstGui)) return;

        for (final Object h : gui.currenthandlers) {
            if (!(h instanceof final IRecipeHandler r)) continue;
            final String ident = r.getOverlayIdentifier();
            if (ident != null && !ident.isEmpty()
                && !RecipeInfo.hasOverlayHandler(GuiContainerWrapper.class, ident)) {
                API.registerGuiOverlayHandler(GuiContainerWrapper.class, HANDLER, ident);
            }
        }
    }

    @SubscribeEvent
    public void onPostButtonUpdate(final UpdateRecipeButtonsEvent.Post event) {
        final GuiRecipe<?> gui = (GuiRecipe<?>) event.gui;
        addPlanButton(event);
        if (!com.gtnhplanner.ui.Planner.isPlanner(gui.firstGui)) return;

        for (final GuiRecipeButton btn : event.buttonList) {
            if (btn instanceof GuiOverlayButton) {
                ((GuiOverlayButton) btn).setRequireShiftForOverlayRecipe(false);
            }
        }
    }

    /** The plan button, at the top of NEI's column of recipe buttons (+ at the bottom, the star above it). */
    private static void addPlanButton(final UpdateRecipeButtonsEvent.Post event) {
        final RecipeHandlerRef ref = refOf(event);
        if (ref == null || !PlanOverlayHandler.plannable(ref.handler, ref.recipeIndex)) return;
        int x, top;
        try {
            x = Math.min(166, event.width) - GuiRecipeButton.BUTTON_WIDTH;
            top = event.height - 5;
        } catch (final NoSuchFieldError older) {
            // NEI before 2.8.155 (GTNH 2.9's betas) has no size on the event: the button goes above NEI's own, or not
            // at all when there are none to stand on.
            if (event.buttonList.isEmpty()) return;
            x = 0;
            top = Integer.MAX_VALUE;
        }
        for (final GuiRecipeButton b : event.buttonList) {
            x = b.xPosition;
            top = Math.min(top, b.yPosition);
        }
        event.buttonList.add(new PlanButton(ref, x, top - GuiRecipeButton.BUTTON_HEIGHT - 1));
    }

    /** The event's recipe; an older NEI's event has none, but its buttons (+, the star) each carry it. */
    private static RecipeHandlerRef refOf(final UpdateRecipeButtonsEvent.Post event) {
        try {
            return event.handlerRef;
        } catch (final NoSuchFieldError older) {
            for (final GuiRecipeButton b : event.buttonList) if (b.handlerRef != null) return b.handlerRef;
            return null;
        }
    }

    @Override
    public String getName() {
        return GtnhPlanner.MODID;
    }

    @Override
    public String getVersion() {
        return Tags.VERSION;
    }
}
