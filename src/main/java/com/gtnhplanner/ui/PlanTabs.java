package com.gtnhplanner.ui;

import static com.gtnhplanner.ui.BoardText.tr;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Stencil;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.ui.popup.PickList;
import com.gtnhplanner.ui.popup.Popup;
import com.gtnhplanner.ui.popup.TextPopup;
import com.gtnhplanner.ui.sound.Sfx;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * The plan tabs on the top bar: one per open plan, then "+". A tab is only a plan that is open; closing it (its x,
 * or a middle click) keeps the plan, in the library's My plans, as on the website. Click switches; right-click
 * renames, copies, closes or deletes; the active tab is raised like a card.
 *
 * <p>
 * A tab is carried as a card is: a press that moves 3 GUI pixels lifts it, it follows the mouse along the strip, the
 * others glide aside to make room, the strip scrolls when the mouse is held near its edge, letting go drops it in place
 * (and saves the order) and Esc puts it back. A press that does not move is a click and acts when let go.
 *
 * <p>
 * Every tab keeps its name readable. When they do not all fit, the strip scrolls sideways (the wheel, or the thin bar
 * along its bottom), fades at an edge with more beyond it, and keeps the open plan's tab in view; "+" stays put at the
 * end. On a narrow bar the open plan's tab and "+" always fit ({@link TopBar} gives the tabs what its keys leave).
 */
final class PlanTabs extends Widget<PlanTabs> implements Interactable {

    private static final int TAB_MAX = 120, TAB_MIN = 48, TAB_GAP = 2;
    private static final int PLUS = 16;
    /** The close key on a hovered tab. */
    private static final int CLOSE = 9;
    /** How far the fades reach in from a clipped edge, and the scroll bar's thickness. */
    private static final int FADE = 18, BAR_H = 2;
    /** The top bar's colour, which the fades fade into. */
    private static final int BAR_BG = 0x0E0F12;

    private final BoardSession session;
    private int scroll;
    /**
     * The plan whose tab was last brought into view, and the strip's width then: a change of plan scrolls to the new
     * one, and so does a strip that narrows (the top bar laid out again).
     */
    private int shownActive = -1, shownStrip;
    private boolean draggingBar;
    private int barGrab;

    /** Pressed slop in GUI pixels before a tab is carried, as the board's. */
    private static final int DRAG_SLOP = 6;
    /** How near the strip's edge the mouse scrolls it, and how fast (pixels a second) at the very edge. */
    private static final int EDGE = 20, EDGE_SPEED = 600;
    /** How fast tabs glide to their places: about 120 ms to get there. */
    private static final float GLIDE_SECONDS = 0.035f;

    /** The plan slot pressed (left button, on a tab's body), or -1; a click when let go without moving. */
    private int pressed = -1;
    private Graph pressedPlan;
    private int pressX, grabX;
    /** Whether the pressed tab is in hand, and the open slots in the order they would take now. */
    private boolean lifted;
    private List<Integer> order = List.of();
    /** Where each tab shows while it glides, in strip coordinates; empty once all are home. */
    private final Map<Graph, Float> shown = new IdentityHashMap<>();
    private long frameNanos;

    PlanTabs(final BoardSession session) {
        this.session = session;
    }

    private static int tabWidth(final Graph g) {
        // Room for the close key a hovered tab shows, so the name is not cut for it.
        return Math.max(TAB_MIN, Math.min(TAB_MAX, Hyb.width(g.getName()) + 14 + CLOSE));
    }

    /** One tab: the plan slot it shows, where it is in the strip (before scrolling) and how wide. */
    private record Tab(int slot, int x, int w) {}

    /** The width the tabs scroll in: the bar less the "+" key. */
    private int stripW() {
        return Math.max(0, getArea().width - PLUS - 4);
    }

    /** The room the tabs and "+" take with every tab at its own width, the strip's end not counted. */
    int want() {
        final List<Graph> slots = session.slots();
        int w = 0;
        for (final int slot : Plan.getInstance()
            .openSlots()) w += tabWidth(slots.get(slot)) + TAB_GAP;
        return w + PLUS + 4;
    }

    /** Every open plan's tab, side by side at full width; the strip shows a window of them. */
    private List<Tab> tabs() {
        final List<Graph> slots = session.slots();
        final List<Tab> out = new ArrayList<>();
        int x = 0;
        final int most = Math.max(TAB_MIN, stripW());
        final List<Integer> open = Plan.getInstance()
            .openSlots();
        if (pressed >= 0 && !validPress(open)) cancel();
        for (final int slot : lifted ? order : open) {
            final int w = Math.min(most, tabWidth(slots.get(slot)));
            out.add(new Tab(slot, x, w));
            x += w + TAB_GAP;
        }
        return out;
    }

    private static int contentW(final List<Tab> tabs) {
        if (tabs.isEmpty()) return 0;
        final Tab last = tabs.get(tabs.size() - 1);
        return last.x() + last.w();
    }

    private int maxScroll(final List<Tab> tabs) {
        return Math.max(0, contentW(tabs) - stripW());
    }

    /** The "+" key: right after the last tab, or at the strip's end once the tabs fill it. */
    private Tab plus(final List<Tab> tabs) {
        return new Tab(-1, Math.min(contentW(tabs) + TAB_GAP, stripW() + 4), PLUS);
    }

    /**
     * Scrolls the open plan's tab into view when the open plan changes or the strip's width does; keeps the scroll in
     * range.
     */
    private void follow(final List<Tab> tabs) {
        final int active = session.activeSlot(), strip = stripW();
        if (active != shownActive || strip != shownStrip) {
            shownActive = active;
            shownStrip = strip;
            for (final Tab t : tabs) {
                if (t.slot() != active) continue;
                if (t.x() < scroll) scroll = t.x();
                else if (t.x() + t.w() > scroll + stripW()) scroll = t.x() + t.w() - stripW();
            }
        }
        scroll = Math.max(0, Math.min(maxScroll(tabs), scroll));
    }

    /** While the plan solves, a short cyan line runs along the bottom of its tab. */
    private static void solving(final int x, final int w, final int h) {
        if (!PlannerSettings.animateValues()) {
            Hyb.rect(x + 1, h - 2, w - 2, 1, 0xFF22D3EE);
            return;
        }
        final int seg = Math.max(8, w / 3);
        final int at = (int) ((w + seg) * (System.currentTimeMillis() % 900) / 900) - seg;
        final int from = Math.max(1, at), to = Math.min(w - 1, at + seg);
        if (to > from) Hyb.rect(x + from, h - 2, to - from, 1, 0xFF22D3EE);
    }

    private int mouseX() {
        return getContext().getAbsMouseX() - getArea().x;
    }

    private int mouseY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    /** The GUI rectangle {x, y, w, h} of a plan's tab by its name, or of the "+" key for "+"; null when hidden. */
    int[] tabRect(final String name) {
        final List<Tab> tabs = tabs();
        final com.cleanroommc.modularui.widget.sizer.Area a = getArea();
        if ("+".equals(name)) {
            final Tab p = plus(tabs);
            return new int[] { a.x + p.x(), a.y, p.w(), a.height };
        }
        final List<Graph> slots = session.slots();
        for (final Tab t : tabs) {
            if (!slots.get(t.slot())
                .getName()
                .equals(name)) continue;
            final int x = t.x() - scroll;
            if (x + t.w() <= 0 || x >= stripW()) return null;
            return new int[] { a.x + x, a.y, t.w(), a.height };
        }
        return null;
    }

    /** The tab under the mouse, at its place on screen (scroll applied); "+" has slot -1. */
    private Tab tabAtMouse() {
        final int mx = mouseX();
        final List<Tab> tabs = tabs();
        final Tab plus = plus(tabs);
        if (mx >= plus.x() && mx < plus.x() + plus.w()) return plus;
        if (mx < 0 || mx >= stripW()) return null;
        for (final Tab t : tabs) {
            final int x = t.x() - scroll;
            if (mx >= x && mx < x + t.w()) return new Tab(t.slot(), x, t.w());
        }
        return null;
    }

    /** Whether the mouse is on the scroll bar's band along the strip's bottom, while there is one. */
    private boolean onBar() {
        return maxScroll(tabs()) > 0 && mouseY() >= getArea().height - 4 && mouseX() >= 0 && mouseX() < stripW();
    }

    /** Whether the mouse is on a tab's close key; every tab has one, the last too (the library shows then). */
    private boolean onClose(final Tab t) {
        return t.slot() >= 0 && mouseX() >= t.x() + t.w() - CLOSE - 3;
    }

    @Override
    public void draw(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        final List<Tab> tabs = tabs();
        follow(tabs);
        final List<Graph> slots = session.slots();
        final int h = getArea().height, strip = stripW(), max = maxScroll(tabs);
        final Tab hover = isHovering() && !draggingBar && !lifted ? tabAtMouse() : null;
        final float dt = frameTime();
        carry(tabs, slots, dt);
        Stencil.apply(0, 0, strip, h, context);
        Tab inHand = null;
        float handX = 0;
        for (final Tab t : tabs) {
            final float fx = glided(slots.get(t.slot()), t.x(), dt);
            if (lifted && t.slot() == pressed) {
                inHand = t;
                handX = fx;
                continue;
            }
            final int x = Math.round(fx) - scroll, w = t.w();
            if (x + w <= 0 || x >= strip) continue;
            drawTab(t.slot(), x, w, h, slots, hover != null && hover.slot() == t.slot() ? hover : null);
        }
        if (inHand != null) drawTab(inHand.slot(), Math.round(handX) - scroll, inHand.w(), h, slots, null);
        Stencil.remove();
        // More beyond an edge: the tabs fade out into the bar there.
        if (scroll > 0) fade(0, h, true);
        if (scroll < max) fade(strip - FADE, h, false);
        if (max > 0 && (isHovering() || draggingBar)) {
            final int thumb = Math.max(16, strip * strip / Math.max(1, contentW(tabs)));
            final int tx = (strip - thumb) * scroll / max;
            final boolean hot = draggingBar || onBar();
            Hyb.rect(0, h - BAR_H, strip, BAR_H, 0x60000000);
            Hyb.rect(tx, h - BAR_H, thumb, BAR_H, hot ? Hyb.INK : 0xFF6A6C74);
        }
        final Tab plus = plus(tabs);
        drawTab(-1, plus.x(), plus.w(), h, slots, hover != null && hover.slot() < 0 ? hover : null);
    }

    /** Seconds since the last frame, at most 50 ms. */
    private float frameTime() {
        final long now = System.nanoTime();
        final float dt = frameNanos == 0 ? 0 : Math.min(0.05f, (now - frameNanos) / 1e9f);
        frameNanos = now;
        return dt;
    }

    /**
     * Where a tab shows this frame: where it belongs, unless it is still gliding there from where it was (or, in hand,
     * where the mouse has it).
     */
    private float glided(final Graph g, final int target, final float dt) {
        final Float from = shown.get(g);
        if (from == null) return target;
        if (lifted && g == slotGraph(pressed)) return from;
        final float at = from + (target - from) * (1 - (float) Math.exp(-dt / GLIDE_SECONDS));
        if (!PlannerSettings.animateMovement() || Math.abs(target - at) < 0.5f) {
            shown.remove(g);
            return target;
        }
        shown.put(g, at);
        return at;
    }

    private Graph slotGraph(final int slot) {
        final List<Graph> slots = session.slots();
        return slot >= 0 && slot < slots.size() ? slots.get(slot) : null;
    }

    /** The tab in hand's frame: lifts it past the slop, follows the mouse, scrolls at the edge, finds its place. */
    private void carry(final List<Tab> tabs, final List<Graph> slots, final float dt) {
        if (pressed < 0) return;
        if (!lifted) {
            if (Math.abs(mouseX() - pressX) < DRAG_SLOP) return;
            lifted = true;
            order = new ArrayList<>(
                Plan.getInstance()
                    .openSlots());
            for (final Tab t : tabs) shown.put(slots.get(t.slot()), (float) t.x());
            Sfx.LIFT.play();
        }
        final int strip = stripW(), mx = mouseX();
        final int into = mx < EDGE ? mx - EDGE : mx > strip - EDGE ? mx - (strip - EDGE) : 0;
        if (into != 0 && dt > 0) {
            final float speed = Math.min(1f, Math.abs(into) / (float) EDGE) * EDGE_SPEED;
            scroll = Math.max(0, Math.min(maxScroll(tabs), scroll + Math.round(Math.signum(into) * speed * dt)));
        }
        final List<Integer> before = Plan.getInstance()
            .openSlots();
        final int[] widths = new int[before.size()];
        final int most = Math.max(TAB_MIN, stripW());
        int held = 0, width = 0;
        for (int i = 0; i < widths.length; i++) {
            widths[i] = Math.min(most, tabWidth(slots.get(before.get(i))));
            if (before.get(i) == pressed) {
                held = i;
                width = widths[i];
            }
        }
        final float left = Math.max(0, Math.min(Math.max(0, contentW(tabs) - width), mx + scroll - grabX));
        shown.put(slots.get(pressed), left);
        final int slot = TabOrder.slotAt(widths, held, left + width / 2f, TAB_GAP);
        final List<Integer> next = TabOrder.orderWith(before, pressed, slot);
        if (!next.equals(order)) {
            order = next;
            Sfx.TICK.play();
        }
    }

    /** Another window can close, replace or delete a plan between the press and the next frame. */
    private boolean validPress(List<Integer> open) {
        return slotGraph(pressed) == pressedPlan && TabOrder.valid(open, pressed, order);
    }

    /** Esc: puts a tab in hand back where it was; false when none is. */
    boolean cancel() {
        draggingBar = false;
        if (pressed < 0) return false;
        pressedPlan = null;
        pressed = -1;
        lifted = false;
        order = List.of();
        return true;
    }

    /** Ctrl+Shift+Left or Right: moves the open plan's tab one place. */
    boolean moveActive(final int by) {
        if (lifted) return false;
        final List<Integer> open = Plan.getInstance()
            .openSlots();
        final List<Integer> next = TabOrder.stepped(open, session.activeSlot(), by);
        if (next.equals(open)) return true;
        final List<Graph> slots = session.slots();
        for (final Tab t : tabs()) shown.put(slots.get(t.slot()), (float) t.x());
        Sfx.TICK.play();
        session.reorderTabs(next);
        return true;
    }

    /** A soft edge {@value #FADE} wide in the bar's colour: opaque at the strip's edge, clear inward. */
    private static void fade(final int x, final int h, final boolean leftEdge) {
        for (int i = 0; i < FADE; i++) {
            final float a = (FADE - i) / (float) FADE;
            final int col = leftEdge ? x + i : x + FADE - 1 - i;
            Hyb.rect(col, 0, 1, h, (int) (a * a * 255) << 24 | BAR_BG);
        }
    }

    private void drawTab(final int slot, final int x, final int w, final int h, final List<Graph> slots,
        final Tab hover) {
        final boolean plus = slot < 0, hot = hover != null;
        final boolean active = !plus && slot == session.activeSlot();
        if (active) {
            Hyb.rect(x, 0, w, h, Hyb.RING);
            Hyb.rect(x + 1, 1, w - 2, h - 1, Hyb.FRAME);
            Hyb.rect(x + 1, 1, w - 2, 1, Hyb.HIGHLIGHT);
            if (session.solvingVisibly()) solving(x, w, h);
        } else {
            Hyb.rect(x, 1, w, h - 1, hot ? 0xFF2D2F35 : 0xFF1C1E22);
        }
        final boolean tasks = !plus && com.gtnhplanner.data.flowchart.Tasks.TASKS.equals(
            slots.get(slot)
                .getPrimaryView());
        if (tasks) Hyb.rect(x + 1, 1, w - 2, h - 1, com.gtnhplanner.ui.task.TaskLook.TINT_FAINT);
        if (plus) {
            Hyb.textCentered("+", x + w / 2f + 0.5f, (h - 8) / 2f, hot ? 0xFFFFFFFF : Hyb.MUTED);
            return;
        }
        // Hovered, the name makes room for the close key at its end.
        final boolean closable = hot;
        final String name = slots.get(slot)
            .getName();
        final int icon = tasks ? com.gtnhplanner.ui.task.TaskLook.ICON_W + 3 : 0;
        if (tasks)
            com.gtnhplanner.ui.task.TaskLook.checklist(x + 5, (h - 8) / 2f, com.gtnhplanner.ui.task.TaskLook.TINT);
        Hyb.text(
            Hyb.fit(name, w - 10 - icon - (closable ? CLOSE : 0)),
            x + 5 + icon,
            (h - 8) / 2f,
            active ? 0xFFFFFFFF : Hyb.MUTED);
        if (closable) {
            final int cx = x + w - CLOSE - 2, cy = (h - CLOSE) / 2;
            final boolean onX = onClose(hover);
            if (onX) Hyb.rect(cx, cy, CLOSE, CLOSE, 0xFF4A4C54);
            final int c = onX ? 0xFFFFFFFF : Hyb.MUTED;
            for (int k = 0; k < 5; k++) {
                Hyb.rect(cx + 2 + k, cy + 2 + k, 1, 1, c);
                Hyb.rect(cx + 6 - k, cy + 2 + k, 1, 1, c);
            }
        }
    }

    @Override
    public boolean onMouseScroll(final UpOrDown direction, final int amount) {
        final List<Tab> tabs = tabs();
        if (maxScroll(tabs) <= 0) return false;
        scroll = Math.max(0, Math.min(maxScroll(tabs), scroll + (direction == UpOrDown.UP ? -1 : 1) * 40));
        return true;
    }

    /** Scrolls so the scroll bar's thumb starts at {@code x}. */
    private void scrollBarTo(final int x) {
        final List<Tab> tabs = tabs();
        final int strip = stripW(), max = maxScroll(tabs);
        final int thumb = Math.max(16, strip * strip / Math.max(1, contentW(tabs)));
        if (strip - thumb <= 0) return;
        scroll = Math.max(0, Math.min(max, Math.round((float) Math.max(0, x) * max / (strip - thumb))));
    }

    @Override
    public void onMouseDrag(final int mouseButton, final long timeSinceClick) {
        if (draggingBar) scrollBarTo(mouseX() - barGrab);
    }

    @Override
    public boolean onMouseRelease(final int mouseButton) {
        if (draggingBar) {
            draggingBar = false;
            return true;
        }
        if (mouseButton != 0 || pressed < 0) return false;
        if (!validPress(
            Plan.getInstance()
                .openSlots()))
            return cancel();
        final int slot = pressed;
        final boolean wasLifted = lifted;
        final List<Integer> dropped = order;
        cancel();
        if (!wasLifted) {
            // Never moved: a click.
            session.switchSlot(slot);
            return true;
        }
        Sfx.DROP.play();
        if (!dropped.equals(
            Plan.getInstance()
                .openSlots())) {
            session.reorderTabs(dropped);
        }
        return true;
    }

    @Override
    public Result onMousePressed(final int mouseButton) {
        if (mouseButton == 0 && onBar()) {
            // On the thumb it is taken where it was grabbed; on the track the thumb jumps to centre on the mouse.
            final List<Tab> tabs = tabs();
            final int strip = stripW(), max = maxScroll(tabs);
            final int thumb = Math.max(16, strip * strip / Math.max(1, contentW(tabs)));
            final int tx = max <= 0 ? 0 : (strip - thumb) * scroll / max, mx = mouseX();
            barGrab = mx >= tx && mx < tx + thumb ? mx - tx : thumb / 2;
            draggingBar = true;
            scrollBarTo(mx - barGrab);
            return Result.SUCCESS;
        }
        final Tab t = tabAtMouse();
        if (t == null) return Result.IGNORE;
        if (mouseButton > 2) return Result.IGNORE;
        Hyb.click();
        final int sx = getArea().x + Math.max(0, t.x()), sy = getArea().y + getArea().height + 2;
        if (t.slot() < 0) {
            final List<PickList.Entry> rows = new ArrayList<>();
            rows.add(new PickList.Entry(null, tr("tabs.new"), "", Hyb.INK, false, session::addSlot));
            rows.add(
                new PickList.Entry(
                    null,
                    tr("tabs.tasks"),
                    tr("tabs.tasks_tip"),
                    Hyb.INK,
                    false,
                    session::addTaskBoard));
            rows.add(new PickList.Entry(null, tr("tabs.open"), tr("tabs.mine"), Hyb.INK, false, session::openMyPlans));
            rows.add(new PickList.Entry(null, tr("tabs.paste"), tr("tabs.code"), Hyb.INK, false, session::pastePlan));
            rows.add(
                new PickList.Entry(
                    null,
                    tr("tabs.file"),
                    tr("tabs.pictures"),
                    Hyb.INK,
                    false,
                    () -> com.gtnhplanner.ui.popup.PlanFileMenu.open(session, getPanel(), sx, sy)));
            Popup.open(getPanel(), PickList.popup("gtnhplanner_new_plan", null, rows, false, 190), sx, sy);
            return Result.SUCCESS;
        }
        final int slot = t.slot();
        if (mouseButton == 2 || mouseButton == 0 && onClose(t)) {
            session.closeSlot(slot);
            return Result.SUCCESS;
        }
        if (mouseButton == 0) {
            // Acts when let go: a click switches, a move carries the tab.
            pressed = slot;
            pressedPlan = session.slots()
                .get(slot);
            pressX = mouseX();
            grabX = mouseX() + scroll - t.x() - scroll;
            lifted = false;
            return Result.SUCCESS;
        }
        final Graph g = session.slots()
            .get(slot);
        final List<PickList.Entry> rows = new ArrayList<>();
        rows.add(
            PickList.Entry.of(
                tr("tabs.rename"),
                () -> Popup.open(
                    getPanel(),
                    TextPopup.create(
                        tr("tabs.name"),
                        g.getName(),
                        name -> session.renameSlot(
                            session.slots()
                                .indexOf(g),
                            name),
                        BoardSession.NAME_MAX),
                    sx,
                    sy)));
        rows.add(
            PickList.Entry.of(
                tr("tabs.edit"),
                () -> Popup.open(
                    getPanel(),
                    com.gtnhplanner.ui.popup.DescriptionPopup.create(
                        g.getDescription(),
                        text -> session.setSlotDescription(
                            session.slots()
                                .indexOf(g),
                            text)),
                    sx,
                    sy)));
        rows.add(
            new PickList.Entry(
                null,
                tr("share.copy"),
                tr("tabs.copy_tip"),
                Hyb.INK,
                false,
                () -> session.copyPlan(
                    session.slots()
                        .indexOf(g))));
        rows.add(
            PickList.Entry.of(
                tr("tabs.copy"),
                () -> session.copySlot(
                    session.slots()
                        .indexOf(g))));
        rows.add(
            new PickList.Entry(
                null,
                tr("tabs.close"),
                tr("tabs.keep"),
                Hyb.INK,
                false,
                () -> session.closeSlot(
                    session.slots()
                        .indexOf(g))));
        if (Plan.getInstance()
            .openSlots()
            .size() > 1)
            rows.add(
                new PickList.Entry(
                    null,
                    tr("tabs.others"),
                    tr("tabs.keep"),
                    Hyb.INK,
                    false,
                    () -> session.closeOtherSlots(
                        session.slots()
                            .indexOf(g))));
        rows.add(
            new PickList.Entry(
                null,
                tr("tabs.delete"),
                "",
                Hyb.RED_INK,
                false,
                () -> session.confirmDelete(
                    session.slots()
                        .indexOf(g),
                    getPanel(),
                    sx,
                    sy)));
        Popup.open(getPanel(), PickList.popup("gtnhplanner_tab", null, rows, false, 170), sx, sy);
        return Result.SUCCESS;
    }

    /** Tooltip lines for the tab under the mouse. */
    List<String> hoverLines() {
        if (!isHovering() || draggingBar || onBar() || pressed >= 0) return null;
        final Tab t = tabAtMouse();
        if (t == null) return null;
        if (t.slot() < 0) return List.of(tr("tabs.add_tip"));
        if (onClose(t)) return List.of(tr("tabs.close_tip"));
        return List.of(
            session.slots()
                .get(t.slot())
                .getName(),
            tr("tabs.actions"));
    }
}
