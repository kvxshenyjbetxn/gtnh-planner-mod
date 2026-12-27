package com.gtnhplanner.ui;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiControls;
import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.common.MinecraftForge;

import com.cleanroommc.modularui.screen.ClientScreenHandler;
import com.gtnhplanner.GtnhPlanner;
import com.gtnhplanner.ui.tutorial.TourScreen;
import com.gtnhplanner.ui.tutorial.Tutorial;

import codechicken.nei.recipe.GuiRecipe;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Offscreen owns the move key and the windows. Follow each board by identity, even under NEI. */
public final class SecondWindow {

    private static SecondWindow instance;
    private final Method windows, currentUI, guiScreen, pop, close, isOpen, focused, inScope;
    private final Map<BoardScreen, Object> hosts = new IdentityHashMap<>();
    private Method drawTooltip;
    private BoardScreen closing;

    private SecondWindow() throws ReflectiveOperationException {
        Class<?> api = Class.forName("com.sbancuz.offscreen.api.OffscreenAPI");
        Class<?> type = Class.forName("com.sbancuz.offscreen.window.Window");
        windows = api.getMethod("getWindows");
        currentUI = api.getMethod("getCurrentUI", type);
        guiScreen = currentUI.getReturnType()
            .getMethod("getGuiScreen");
        pop = api.getMethod("pop", type);
        close = type.getMethod("close");
        isOpen = api.getMethod("isOpen", type);
        focused = type.getMethod("isFocused");
        inScope = type.getMethod("runInScope", Consumer.class);
        if (Loader.isModLoaded("chromatictooltips")) {
            try {
                drawTooltip = Class.forName("com.slprime.chromatictooltips.TooltipHandler")
                    .getMethod("drawLastTooltip");
            } catch (ReflectiveOperationException | LinkageError e) {
                GtnhPlanner.LOG.warn("Could not find Chromatic Tooltips' renderer", e);
            }
        }
    }

    public static void register() {
        if (!Loader.isModLoaded("offscreen")) return;
        try {
            instance = new SecondWindow();
            MinecraftForge.EVENT_BUS.register(instance);
            FMLCommonHandler.instance()
                .bus()
                .register(instance);
        } catch (ReflectiveOperationException | LinkageError e) {
            GtnhPlanner.LOG.warn("Second window unavailable. Check the Offscreen version.", e);
        }
    }

    public static boolean available() {
        return instance != null;
    }

    public static boolean shown() {
        return available() && !instance.hosts.isEmpty();
    }

    private static BoardScreen boardOf(GuiScreen gui) {
        GuiScreen root = gui instanceof final GuiRecipe<?> page ? page.firstGui : gui;
        return Planner.screenOf(root) instanceof BoardScreen board ? board : null;
    }

    public static boolean hosted(GuiScreen gui) {
        return shown() && instance.hosts.containsKey(boardOf(gui));
    }

    public static void closeBoard(GuiScreen gui) {
        if (hosted(gui)) instance.closing = boardOf(gui);
    }

    /** Esc can pop the planner and leave the same window open on an inventory underneath. */
    public static void disposed(GuiScreen gui) {
        if (shown() && Planner.screenOf(gui) instanceof BoardScreen board && instance.hosts.remove(board) != null)
            board.session()
                .close();
    }

    public static boolean onRecipePage(GuiScreen gui) {
        return gui instanceof GuiRecipe<?> && hosted(gui);
    }

    /** Chromatic Tooltips normally waits for Forge's DrawScreenEvent.Post, which only the main GUI fires. */
    public static void drawHostedTooltip() {
        if (!available() || instance.drawTooltip == null || boardOf(Minecraft.getMinecraft().currentScreen) == null)
            return;
        try {
            instance.drawTooltip.invoke(null);
        } catch (ReflectiveOperationException | LinkageError e) {
            instance.drawTooltip = null;
            GtnhPlanner.LOG.warn("Could not draw Chromatic Tooltips in the planner window", e);
        }
    }

    /**
     * Offscreen 0.0.5 observes changes to currentScreen after the callback. Let it handle the transition
     * without putting a hosted wrapper on ModularUI's main stack. Newer hosts already intercept these calls.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onGuiOpen(GuiOpenEvent event) {
        if (hosts.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        BoardScreen board = boardOf(mc.currentScreen);
        boolean fromPlanner = hosts.containsKey(board);
        if (fromPlanner && !(mc.currentScreen instanceof GuiRecipe<?>) && event.gui == null) {
            event.setCanceled(true);
            closing = board;
            return;
        }
        Object parent = hosts.get(Planner.screenOf(event.gui));
        if (parent != null && (mc.currentScreen instanceof GuiControls || mc.currentScreen instanceof GuiRecipe<?>)) {
            // F7 may have moved only this page. Never display its live parent in two windows.
            if (top(parent) != mc.currentScreen) {
                event.gui = null;
                return;
            }
        } else if (!fromPlanner || !(event.gui instanceof GuiRecipe<?>)) return;
        event.setCanceled(true);
        mc.currentScreen = event.gui;
    }

    private GuiScreen top(Object host) {
        try {
            Object ui = currentUI.invoke(null, host);
            return ui == null ? null : (GuiScreen) guiScreen.invoke(ui);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A covered board can remain on ModularUI's stack and be disposed by the next inventory close. */
    private static void detachMain(BoardScreen board) {
        var wrapper = board.getScreenWrapper();
        if (ClientScreenHandler.getMuiScreen() != board && !ClientScreenHandler.getMuiStack()
            .contains(wrapper)) return;
        try {
            Class<?> adapter;
            Object receiver = null;
            try {
                adapter = Class.forName("com.sbancuz.offscreen.integration.mui2.Mui2Adapter");
                receiver = adapter.getField("INSTANCE")
                    .get(null);
            } catch (ClassNotFoundException legacy) {
                adapter = Class.forName("com.sbancuz.offscreen.compat.Mui2Compat");
            }
            adapter.getMethod("detachFromMainWindow", GuiScreen.class)
                .invoke(receiver, wrapper.getGuiScreen());
        } catch (ReflectiveOperationException | LinkageError e) {
            GtnhPlanner.LOG.warn("Could not detach the moved planner from ModularUI", e);
        }
    }

    /** F7 can split a page from the board underneath. Esc must not reopen that board here. */
    private static void unlink(GuiRecipe<?> page) {
        page.firstGui = null;
        page.firstGuiGeneral = null;
        page.prevGui = null;
    }

    private void followMoves(Minecraft mc) throws ReflectiveOperationException {
        for (Object host : (Collection<?>) windows.invoke(null)) {
            GuiScreen gui = top(host);
            if (gui instanceof TourScreen) {
                // This transparent overlay has no content outside the main game's world view.
                if (!(boolean) pop.invoke(null, host)) close.invoke(host);
                return;
            }
            BoardScreen board = boardOf(gui);
            if (board == null) continue;
            if (gui instanceof final GuiRecipe<?> page && (Planner.screenOf(mc.currentScreen) == board
                || hosts.containsKey(board) && hosts.get(board) != host)) {
                unlink(page);
                continue;
            }
            if (hosts.get(board) == host) continue;
            hosts.put(board, host);
            detachMain(board);
            board.movedToWindow(true);
        }
        var it = hosts.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            BoardScreen board = entry.getKey();
            boolean back = boardOf(mc.currentScreen) == board;
            if ((boolean) isOpen.invoke(null, entry.getValue())) {
                if (back && mc.currentScreen instanceof final GuiRecipe<?> page) unlink(page);
                if (Planner.screenOf(mc.currentScreen) != board) continue;
            }
            it.remove();
            if (back) board.movedToWindow(false);
            else board.session().close();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) return;
        try {
            followMoves(mc);
            if (Tutorial.active() && (shown() || mc.currentScreen == null)) Tutorial.stop();
            // Leave input dispatch before popping the board. Other screens may be underneath.
            if (closing == null) return;
            BoardScreen board = closing;
            closing = null;
            Object host = hosts.get(board);
            if (host == null || Planner.screenOf(top(host)) != board) return;
            if (!(boolean) pop.invoke(null, host)) close.invoke(host);
            disposed(
                board.getScreenWrapper()
                    .getGuiScreen());
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not follow the moved planner", e);
        }
    }

    public static void shutdown() {
        if (!available()) return;
        instance.hosts.clear();
        instance.closing = null;
    }

    static boolean acceptsInput(BoardScreen board) {
        if (!shown()) return true;
        Object host = instance.hosts.get(board);
        return host == null ? org.lwjgl.opengl.Display.isActive() : focused(host);
    }

    public static boolean inactivePointer() {
        if (!shown() || instance.drawTooltip == null) return false;
        Object host = instance.hosts.get(boardOf(Minecraft.getMinecraft().currentScreen));
        return host == null ? focused() : !focused(host);
    }

    public static boolean focused() {
        if (shown()) for (Object host : instance.hosts.values()) if (focused(host)) return true;
        return false;
    }

    private static boolean focused(Object host) {
        try {
            return (boolean) instance.focused.invoke(host);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Dev harness callbacks need the window's own display, input and currentScreen. */
    public static boolean runInWindow(Runnable action) {
        if (!shown() || instance.hosts.size() != 1) return false;
        Object host = instance.hosts.values()
            .iterator()
            .next();
        try {
            return (boolean) instance.inScope.invoke(host, (Consumer<Object>) ignored -> action.run());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
