package com.gtnhplanner.ui;

import java.lang.reflect.Method;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.util.ChatComponentText;

import org.lwjgl.input.Keyboard;

import com.gtnhplanner.GtnhPlanner;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.InputEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Only the planner window we created. Other mods can have their own Offscreen windows. */
public final class SecondWindow {

    private static SecondWindow instance;
    private final KeyBinding key;

    // Resolve once. Offscreen is optional, and pre-0.0.5 builds lack the scoped input API.
    private final Method open, close, isOpen, title, focused, inScope;
    private Object window;
    private BoardScreen screen;
    private boolean requested;

    private SecondWindow() throws ReflectiveOperationException {
        Class<?> api = Class.forName("com.sbancuz.offscreen.api.OffscreenAPI");
        Class<?> type = Class.forName("com.sbancuz.offscreen.window.Window");
        open = api.getMethod("open", Supplier.class);
        close = type.getMethod("close");
        isOpen = api.getMethod("isOpen", type);
        title = api.getMethod("setTitle", type, String.class);
        focused = type.getMethod("isFocused");
        inScope = type.getMethod("runInScope", Consumer.class);
        key = new KeyBinding("key.gtnhplanner.secondWindow", Keyboard.KEY_F10, "key.categories.neiflowchart");
    }

    public static void register() {
        if (!Loader.isModLoaded("offscreen")) return;
        try {
            instance = new SecondWindow();
            ClientRegistry.registerKeyBinding(instance.key);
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
        return available() && instance.window != null;
    }

    /** Leave the current input dispatch before opening or destroying a native window. */
    public static void request(boolean show) {
        if (available()) instance.requested = show;
    }

    public static boolean shortcut(int code) {
        if (!available() || code == Keyboard.KEY_NONE || code != instance.key.getKeyCode()) return false;
        if (!Keyboard.isRepeatEvent()) request(!shown());
        return true;
    }

    @SubscribeEvent
    public void onKey(InputEvent.KeyInputEvent event) {
        if (key.isPressed()) request(!shown());
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        try {
            if (window != null && !(boolean) isOpen.invoke(null, window)) release();
            if (mc.theWorld == null || mc.thePlayer == null) requested = false;
            if (!requested && window != null) shutdown();
            if (requested && window == null) {
                window = open.invoke(null, (Supplier<BoardScreen>) () -> screen = BoardScreen.create(true));
                if (window == null) throw new IllegalStateException("Offscreen could not create a window");
                title.invoke(null, window, "GTNH Planner");
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not open the planner in a second window", e);
            shutdown();
            if (mc.thePlayer != null) mc.thePlayer.addChatMessage(
                new ChatComponentText("GTNH Planner could not open a second window. See the game log."));
        }
    }

    private void release() {
        requested = false;
        window = null;
        BoardScreen old = screen;
        screen = null;
        if (old != null && Planner.screenOf(Minecraft.getMinecraft().currentScreen) != old) old.session()
            .close();
    }

    public static void shutdown() {
        if (instance == null) return;
        try {
            if (instance.window != null && (boolean) instance.isOpen.invoke(null, instance.window))
                instance.close.invoke(instance.window);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            GtnhPlanner.LOG.warn("Could not close the planner window", e);
        } finally {
            instance.release();
        }
    }

    static boolean acceptsInput(BoardScreen board) {
        if (!shown()) return true;
        return board == instance.screen ? focused() : !focused() && org.lwjgl.opengl.Display.isActive();
    }

    public static boolean focused() {
        if (!shown()) return false;
        try {
            return (boolean) instance.focused.invoke(instance.window);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Client-thread callbacks must run with the correct display, input and currentScreen. */
    public static boolean runInWindow(Runnable action) {
        if (!shown()) return false;
        try {
            return (boolean) instance.inScope.invoke(instance.window, (Consumer<Object>) ignored -> action.run());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
