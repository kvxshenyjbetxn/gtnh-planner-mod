package com.gtnhplanner.nei;

import java.awt.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtnhplanner.hologram.HologramEditor;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.AbstractSubpanel;
import codechicken.nei.ItemPanels;
import codechicken.nei.KeyManager;
import codechicken.nei.LayoutManager;
import codechicken.nei.NEIClientConfig;
import codechicken.nei.PanelWidget;
import codechicken.nei.SearchField;
import codechicken.nei.VisiblityData;
import codechicken.nei.Widget;
import codechicken.nei.api.INEIGuiAdapter;
import codechicken.nei.guihook.GuiContainerManager;

/**
 * NEI beside the hologram editor, ported from Factory Holograms: NEI supplies presentation and search, the editor owns
 * every item drag. {@link Handler} is registered with NEI's other GUI handlers ({@code NEIPlanConfig}).
 */
public final class HologramNeiBrowser {

    private HologramNeiBrowser() {}

    private static GuiContainerManager manager(final HologramEditor gui) {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null
            || mc.currentScreen != gui
            || !NEIClientConfig.isLoaded()
            || LayoutManager.instance() == null) return null;
        return GuiContainerManager.getManager(gui);
    }

    public static void beforeDraw(final HologramEditor gui) {
        final GuiContainerManager manager = manager(gui);
        if (manager == null) return;
        if (gui.isTitleFocused() || !NEIClientConfig.isEnabled() || NEIClientConfig.isHidden())
            LayoutManager.searchField.setFocus(false);
        manager.preDraw();
    }

    public static void draw(final HologramEditor gui, final int mouseX, final int mouseY) {
        final GuiContainerManager manager = manager(gui);
        if (manager == null) return;
        GL11.glPushMatrix();
        try {
            // renderObjects cancels the container-local translation used by vanilla's renderer.
            GL11.glTranslatef(gui.getPanelLeft(), gui.getPanelTop(), 0);
            manager.renderObjects(mouseX, mouseY);
        } finally {
            GL11.glPopMatrix();
        }
    }

    public static void drawTooltips(final HologramEditor gui, final int mouseX, final int mouseY) {
        final Widget widget = widgetAt(gui, mouseX, mouseY);
        if ((widget == null || (pagePanel(widget) == null && widget != LayoutManager.searchField))
            && subpanelAt(gui, mouseX, mouseY) == null) return;
        final GuiContainerManager manager = manager(gui);
        if (manager != null) manager.renderToolTips(mouseX, mouseY);
    }

    public static ItemStack stackAt(final HologramEditor gui, final int x, final int y) {
        // Subpanels first: getWidgetUnderMouse may report another widget over the history area.
        final Widget sub = subpanelAt(gui, x, y);
        if (sub != null) return iconCopy(sub.getStackMouseOver(x, y));
        final Widget widget = widgetAt(gui, x, y);
        if (widget == null || (widget != ItemPanels.itemPanel && widget != ItemPanels.bookmarkPanel)) return null;
        return iconCopy(widget.getStackMouseOver(x, y));
    }

    public static boolean mouseDown(final HologramEditor gui, final int x, final int y, final int button) {
        if (manager(gui) == null) return false;
        final Widget widget = widgetAt(gui, x, y);
        final SearchField search = LayoutManager.searchField;
        if (widget != search) search.setFocus(false);
        // History/craftables: the editor starts its own ghost drag.
        if (subpanelAt(gui, x, y) != null) return false;
        if (widget != null && widget == search && search.isVisible()) {
            if (button == 0 || button == 1) search.handleClick(x, y, button);
            return true;
        }
        final PanelWidget<?> panel = pagePanel(widget);
        if (panel != null && widget != panel) {
            if (button == 0 || button == 1) widget.handleClick(x, y, button);
            return true;
        }
        // Never call a panel's own click: the editor starts its own drag.
        return false;
    }

    public static boolean mouseWheel(final HologramEditor gui, final int x, final int y, final int delta) {
        final PanelWidget<?> panel = pagePanel(widgetAt(gui, x, y));
        if (panel == null || delta == 0) return false;
        panel.getGrid()
            .shiftPage(delta > 0 ? -1 : 1);
        return true;
    }

    public static boolean keyTyped(final HologramEditor gui, final char character, final int key) {
        if (manager(gui) == null) return false;
        final SearchField search = LayoutManager.searchField;
        if (gui.isTitleFocused()) {
            search.setFocus(false);
            return false;
        }
        if (!NEIClientConfig.isEnabled() || NEIClientConfig.isHidden()) search.setFocus(false);
        if (!NEIClientConfig.isEnabled()) return false;
        if (!NEIClientConfig.isHidden() && search.isVisible() && search.focused()) {
            if (matchesKey("gui.getprevioussearch", key) || matchesKey("gui.getnextsearch", key))
                search.lastKeyTyped(key, character);
            else search.handleKeyPress(key, character);
            return true;
        }
        if (matchesKey("gui.hide", key)) {
            if (!Keyboard.isRepeatEvent()) {
                NEIClientConfig.toggleBooleanSetting("inventory.hidden");
                search.setFocus(false);
                LayoutManager.layout(gui);
            }
            return true;
        }
        if (NEIClientConfig.isHidden()) return false;
        if (search.isVisible() && matchesKey("gui.search", key)) {
            search.setFocus(true);
            return true;
        }
        final int direction = matchesKey("gui.next", key) ? 1 : matchesKey("gui.prev", key) ? -1 : 0;
        if (direction == 0) return false;
        final Point mouse = GuiDraw.getMousePosition();
        final PanelWidget<?> panel = pagePanel(widgetAt(gui, mouse.x, mouse.y));
        if (panel == null) return false;
        panel.getGrid()
            .shiftPage(direction);
        return true;
    }

    public static void close(final HologramEditor gui) {
        final Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != null && mc.currentScreen == gui
            && NEIClientConfig.isLoaded()
            && LayoutManager.searchField != null) LayoutManager.searchField.setFocus(false);
    }

    private static Widget widgetAt(final HologramEditor gui, final int x, final int y) {
        if (manager(gui) == null || !NEIClientConfig.isEnabled()
            || NEIClientConfig.isHidden()
            || overlaps(gui, x, y, 1, 1)) return null;
        return LayoutManager.instance()
            .getWidgetUnderMouse(x, y);
    }

    /** History/craftables subpanels are not reported by getWidgetUnderMouse. */
    private static Widget subpanelAt(final HologramEditor gui, final int x, final int y) {
        if (manager(gui) == null || !NEIClientConfig.isEnabled()
            || NEIClientConfig.isHidden()
            || overlaps(gui, x, y, 1, 1)
            || ItemPanels.itemPanel == null) return null;
        final AbstractSubpanel history = ItemPanels.itemPanel.historyPanel;
        if (NEIClientConfig.showHistoryPanelWidget() && history != null && history.contains(x, y)) return history;
        final AbstractSubpanel craftables = ItemPanels.itemPanel.craftablesPanel;
        if (NEIClientConfig.showCraftablesPanelWidget() && craftables != null && craftables.contains(x, y))
            return craftables;
        return null;
    }

    private static PanelWidget<?> pagePanel(final Widget widget) {
        if (widget == null) return null;
        final PanelWidget<?> items = ItemPanels.itemPanel;
        final PanelWidget<?> bookmarks = ItemPanels.bookmarkPanel;
        if (items != null && (widget == items || widget == items.pagePrev || widget == items.pageNext)) return items;
        if (bookmarks != null && (widget == bookmarks || widget == bookmarks.pagePrev || widget == bookmarks.pageNext))
            return bookmarks;
        return null;
    }

    private static boolean matchesKey(final String binding, final int key) {
        // Match this event, not an unrelated key that happens to be held at the same time.
        if (key == Keyboard.KEY_NONE) return false;
        try {
            return key == KeyManager.getKeyCode(binding) && KeyManager.isHashDown(binding);
        } catch (final LinkageError e) {
            // NEI before beta-2 has neither method: the panel's NEI keys do nothing there.
            return false;
        }
    }

    private static ItemStack iconCopy(final ItemStack stack) {
        if (stack == null || stack.getItem() == null) return null;
        final ItemStack copy = stack.copy();
        copy.stackSize = 1;
        return copy;
    }

    private static boolean overlaps(final HologramEditor gui, final int x, final int y, final int width,
        final int height) {
        return x < gui.getPanelLeft() + gui.getPanelWidth() && x + width > gui.getPanelLeft()
            && y < gui.getPanelTop() + gui.getPanelHeight()
            && y + height > gui.getPanelTop();
    }

    /** NEI's view of the editor: no cheat buttons, its list drawn only beside the panel, drops into the editor. */
    public static final class Handler extends INEIGuiAdapter {

        @Override
        public VisiblityData modifyVisiblity(final GuiContainer gui, final VisiblityData visibility) {
            if (gui instanceof HologramEditor) {
                visibility.showUtilityButtons = false;
                visibility.enableDeleteMode = false;
            }
            return visibility;
        }

        @Override
        public boolean hideItemPanelSlot(final GuiContainer gui, final int x, final int y, final int width,
            final int height) {
            return gui instanceof final HologramEditor editor && overlaps(editor, x, y, width, height);
        }

        @Override
        public boolean handleDragNDrop(final GuiContainer gui, final int x, final int y, final ItemStack stack,
            final int button) {
            if (!(gui instanceof final HologramEditor editor)) return false;
            final Minecraft mc = Minecraft.getMinecraft();
            if (button == 0 && mc.theWorld != null
                && mc.thePlayer != null
                && mc.currentScreen == gui
                && NEIClientConfig.isLoaded()
                && NEIClientConfig.isEnabled()
                && !NEIClientConfig.isHidden()) {
                final ItemStack copy = iconCopy(stack);
                if (copy != null) editor.acceptBrowserDrop(x, y, copy);
            }
            // A rejected drop must not fall through to inventory handlers; the source stack is never consumed.
            return true;
        }
    }
}
