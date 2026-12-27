package com.gtnhplanner.ui.library;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Stencil;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.data.flowchart.Plan;
import com.gtnhplanner.data.flowchart.Port;
import com.gtnhplanner.ui.BoardSession;
import com.gtnhplanner.ui.Resources;
import com.gtnhplanner.ui.popup.PickList;
import com.gtnhplanner.ui.popup.Popup;
import com.gtnhplanner.ui.popup.Tip;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

/**
 * The player's plans, all of them, open in a tab or not: a search by name, a sort, filters by tier, power and what a
 * plan makes or takes, and the plans as tiles. It takes the board's place while it is open.
 */
public final class LibraryView extends ParentWidget<LibraryView> implements Interactable {

    private static final int HEAD_H = 24, PAD = 8, GAP = 6, TILE_MIN_W = 214, TILE_H = 50;
    private static final int TILE_BG = 0xFF24262B, TILE_HOT = 0xFF2E3036, TILE_EDGE = 0xFF3A3C43;
    private static final int CYAN = 0xFF22D3EE;

    /** How the plans are ordered; kept while the game runs, not saved. */
    private static Plan.Sort mySort = Plan.Sort.LAST_OPENED;

    /**
     * The filters, kept while the game runs like the sort: highest tier index and EU/t (-1 for any), resources.
     */
    private static int myMaxTier = -1, myMaxPower = -1;
    private static final java.util.Set<String> myMakes = new java.util.LinkedHashSet<>(),
        myTakes = new java.util.LinkedHashSet<>();

    private static final String[] TIERS = { "ULV", "LV", "MV", "HV", "EV", "IV", "LuV", "ZPM", "UV", "UHV", "UEV",
        "UIV", "UMV", "UXV", "MAX" };

    private final BoardSession session;
    private final Runnable close;
    private final TextFieldWidget searchField;
    private String searchText = "";

    private int scroll, contentH;
    private final com.gtnhplanner.ui.theme.ScrollBar bar = new com.gtnhplanner.ui.theme.ScrollBar();

    private enum Kind {
        MY_SORT,
        MY_TIER,
        MY_POWER,
        MY_MAKES,
        MY_FILTERS,
        MY_TAKES,
        CLOSE,
        MY_TILE,
        NEW_TILE
    }

    private record Hit(Kind kind, int x0, int y0, int x1, int y1, @Nullable Object data) {

        boolean contains(final int x, final int y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    private final List<Hit> hits = new ArrayList<>(), lastHits = new ArrayList<>();

    /** Game stacks for the plans' faces, looked up once each. */
    private final Map<String, Object> icons = new HashMap<>();

    /**
     * @param close back to the board
     */
    public LibraryView(final BoardSession session, final Runnable close) {
        this.session = session;
        this.close = close;
        searchField = new TextFieldWidget()
            .value(new StringValue.Dynamic(() -> searchText, s -> searchText = s == null ? "" : s))
            .hintText("Find a plan");
        child(searchField);
    }

    /** The GUI rectangle {x, y, w, h} of a part, for the tour: "search" its search field, "all" the whole view. */
    public int[] partRect(final String id) {
        final com.cleanroommc.modularui.widget.sizer.Area a = getArea();
        if ("all".equals(id)) return new int[] { a.x, a.y, a.width, a.height };
        if ("search".equals(id)) {
            final com.cleanroommc.modularui.widget.sizer.Area f = searchField.getArea();
            return new int[] { f.x, f.y, f.width, f.height };
        }
        return null;
    }

    /** The search field, for the tour to type into. */
    public TextFieldWidget searchField() {
        return searchField;
    }

    /** Works out the stats the sorts and filters need, while the plans show. */
    private final StatsBackfill backfill = new StatsBackfill();

    @Override
    public void dispose() {
        backfill.stop();
        super.dispose();
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        backfill.tick();
        final String live = searchField.getText();
        if (live == null) return;
        if (!live.equals(searchText)) scroll = 0;
        searchText = live;
    }

    // region Layout

    int gridRight() {
        return getArea().width - PAD;
    }

    int columns() {
        final int w = gridRight() - PAD;
        return Math.max(1, (w + GAP) / (TILE_MIN_W + GAP));
    }

    int tileW() {
        final int cols = columns();
        return (gridRight() - PAD - (cols - 1) * GAP) / cols;
    }

    // endregion

    @Override
    public void draw(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        hits.clear();
        final int w = getArea().width, h = getArea().height;
        final float z = context.getCurrentDrawingZ();
        Hyb.rect(0, 0, w, h, Hyb.CANVAS);
        final Hit hover = hitAt(lastHits);
        drawHeader(w, hover);
        final int top = HEAD_H + 4;
        Stencil.apply(0, top, gridRight() + PAD, h - top, context);
        drawMine(top, h, z, hover);
        Stencil.remove();
        lastHits.clear();
        lastHits.addAll(hits);
    }

    /** Tips wait until the mouse has rested on their thing a moment. */
    private final Tip.Wait tipWait = new Tip.Wait();

    @Override
    public void drawOverlay(final ModularGuiContext context, final WidgetThemeEntry<?> widgetTheme) {
        super.drawOverlay(context, widgetTheme);
        final Hit hover = hitAt(lastHits);
        if (!tipWait.ready(hover)) return;
        final List<String> lines = tip(hover);
        if (lines.isEmpty()) return;
        final Tip tip = Tip.ofLines(lines);
        if (tip != null) tip.drawNear(localX(), localY(), getArea().width, getArea().height);
    }

    private void drawHeader(final int w, final Hit hover) {
        Hyb.rect(0, 0, w, HEAD_H, 0xFF2A2D33);
        Hyb.rect(0, HEAD_H - 1, w, 1, Hyb.RING);
        int x = PAD;
        final int own = Plan.getInstance()
            .getGraphs()
            .size();
        x = title(x, "MY PLANS", Integer.toString(own)) + 12;
        // Right to left: close, then the sort and the filters.
        int right = w - PAD;
        // With no plan open there is no board to go back to: no close key.
        right = (Plan.getInstance()
            .hasOpenTab() ? closeKey(right, 4, Kind.CLOSE, hover) : right) - 8;
        right = key(right, mySort.label, Kind.MY_SORT, hover) - 4;
        right = myFilterKeys(x, right, hover);
        right -= 4;
        searchField.pos(x, 5)
            .size(Math.max(80, Math.min(240, right - x)), 14);
    }

    /** A dropdown key, right-aligned at {@code right}; returns its left edge. */
    private int key(final int right, final String label, final Kind kind, final Hit hover) {
        final int kw = Hyb.width(label) + 18, x = right - kw;
        final boolean hot = hover != null && hover.kind() == kind;
        Hyb.bevel(x, 4, kw, 16, hot ? Hyb.KEY_HOVER : Hyb.KEY, Hyb.KEY_HI, Hyb.KEY_LO, 0, 1);
        Hyb.text(label, x + 5, 8, Hyb.INK);
        // A chevron.
        final int cx = x + kw - 9;
        Hyb.rect(cx, 11, 5, 1, Hyb.MUTED);
        Hyb.rect(cx + 1, 12, 3, 1, Hyb.MUTED);
        Hyb.rect(cx + 2, 13, 1, 1, Hyb.MUTED);
        hits.add(new Hit(kind, x, 4, right, 20, null));
        return x;
    }

    private int closeKey(final int right, final int y, final Kind kind, final Hit hover) {
        final int x = right - 16;
        final boolean hot = hover != null && hover.kind() == kind;
        Hyb.bevel(x, y, 16, 16, hot ? Hyb.KEY_HOVER : Hyb.KEY, Hyb.KEY_HI, Hyb.KEY_LO, 0, 1);
        Hyb.textCentered("x", x + 8.5f, y + 4, Hyb.INK);
        hits.add(new Hit(kind, x, y, right, y + 16, null));
        return x;
    }

    /** A placeholder for a plan with nothing to show as its face. */
    private static void blankFace(final int x, final int y, final int size) {
        Hyb.rect(x, y, size, size, 0xFF1B1D21);
        final int c = 0xFF4A4C54, m = size / 4;
        Hyb.rect(x + m, y + m, size / 5, size / 5, c);
        Hyb.rect(x + size - m - size / 5, y + size - m - size / 5, size / 5, size / 5, c);
    }

    // region My plans

    /** The header's name and count, underlined in cyan. */
    private int title(final int x, final String label, final String count) {
        Hyb.text(label, x, 8, Hyb.INK);
        int end = x + Hyb.width(label) + 5;
        final int cw = Hyb.width(count) + 6;
        Hyb.rect(end, 7, cw, 10, 0xFF353942);
        Hyb.text(count, end + 3, 8, 0xFFA3A3A3);
        end += cw;
        Hyb.rect(x, HEAD_H - 3, end - x, 2, CYAN);
        return end;
    }

    /**
     * The player's own plans, sorted as chosen; My plans starts with a tile for a new one.
     */
    private void drawMine(final int top, final int h, final float z, final Hit hover) {
        final Plan plan = Plan.getInstance();
        final List<Graph> graphs = plan.getGraphs();
        final String f = searchText.trim()
            .toLowerCase(Locale.ROOT);
        final List<Integer> shown = new ArrayList<>();
        final boolean filtered = myMaxTier >= 0 || myMaxPower >= 0 || !myMakes.isEmpty() || !myTakes.isEmpty();
        for (final int i : plan.ordered(mySort)) {
            if (filtered && !com.gtnhplanner.data.flowchart.PlanStats.passes(
                graphs.get(i)
                    .getStats(),
                myMaxTier,
                myMaxPower < 0 ? -1 : powerCap(myMaxPower),
                myMakes,
                myTakes)) continue;
            if (f.isEmpty() || graphs.get(i)
                .getName()
                .toLowerCase(Locale.ROOT)
                .contains(f)) shown.add(i);
        }
        final int cols = columns(), tw = tileW(), y0 = top + PAD - scroll;
        int n = 0;
        if (f.isEmpty() && !filtered) {
            newTile(PAD, y0, tw, hover);
            n = 1;
        }
        for (final int slot : shown) {
            final int tx = PAD + n % cols * (tw + GAP), ty = y0 + n / cols * (TILE_H + GAP);
            if (ty + TILE_H >= top && ty <= h) planTile(slot, graphs.get(slot), tx, ty, tw, z, hover);
            n++;
        }
        if (n == 0) Hyb.textCentered(
            filtered ? "No plan fits those filters." : "No plan by that name.",
            (PAD + gridRight()) / 2f,
            top + (h - top) / 2f,
            Hyb.MUTED);
        contentH = (n + cols - 1) / cols * (TILE_H + GAP) + PAD;
        // The sorts and filters by stats wait on plans not yet worked out.
        final String working = (filtered || mySort.ordinal() >= Plan.Sort.TIER.ordinal()) ? backfill.line() : null;
        if (working != null) Hyb.textRight(Hyb.fit(working, gridRight() - PAD), gridRight(), h - 11, Hyb.MUTED);
        final int visible = h - top, max = Math.max(0, contentH - visible);
        if (scroll > max) scroll = max;
        scroll = bar
            .draw(gridRight() + PAD, top, visible, contentH, scroll, isHovering() && bar.contains(localX(), localY()));
    }

    private void newTile(final int x, final int y, final int w, final Hit hover) {
        final boolean hot = hover != null && hover.kind() == Kind.NEW_TILE;
        Hyb.dashed(x, y, w, TILE_H, hot ? CYAN : 0xFF4A4C54, 4, 3);
        if (hot) Hyb.rect(x + 1, y + 1, w - 2, TILE_H - 2, 0x1422D3EE);
        Hyb.textCentered("+ New plan", x + w / 2f, y + TILE_H / 2f - 4, hot ? CYAN : 0xFF9FD9E6);
        hits.add(new Hit(Kind.NEW_TILE, x, y, x + w, y + TILE_H, null));
    }

    /** A plan of yours: what it makes, its name, how big it is, and when it was last open. */
    private void planTile(final int slot, final Graph g, final int x, final int y, final int w, final float z,
        final Hit hover) {
        final boolean hot = hover != null && hover.kind() == Kind.MY_TILE && hover.data() == (Integer) slot;
        final boolean current = slot == session.activeSlot();
        Hyb.rect(x + 3, y + 3, w, TILE_H, 0x66000000);
        Hyb.rect(x, y, w, TILE_H, current ? CYAN : hot ? Hyb.RING : TILE_EDGE);
        Hyb.rect(x + 1, y + 1, w - 2, TILE_H - 2, hot || current ? TILE_HOT : TILE_BG);
        final Object face = planFace(g);
        if (face instanceof final ItemStack item) Hyb.icon(item, null, x + 5, y + 5, 24, z);
        else if (face instanceof final FluidStack fluid) Hyb.icon(null, fluid, x + 5, y + 5, 24, z);
        else blankFace(x + 5, y + 5, 24);
        final boolean tasks = com.gtnhplanner.data.flowchart.Tasks.TASKS.equals(g.getPrimaryView());
        if (tasks) Hyb.rect(x + 1, y + 1, w - 2, TILE_H - 2, com.gtnhplanner.ui.task.TaskLook.TINT_FAINT);
        final int nameX = x + 34 + (tasks ? com.gtnhplanner.ui.task.TaskLook.ICON_W + 3 : 0);
        if (tasks) com.gtnhplanner.ui.task.TaskLook.checklist(x + 34, y + 6, com.gtnhplanner.ui.task.TaskLook.TINT);
        int nameRight = x + w - 6;
        if (g.isOpen()) {
            final String chip = current ? "SHOWING" : "OPEN";
            final int cw = Hyb.width(chip) + 6;
            nameRight -= cw + 4;
            Hyb.rect(nameRight + 4, y + 5, cw, 10, current ? 0xFF1E4A52 : 0xFF353942);
            Hyb.text(chip, nameRight + 7, y + 6, current ? CYAN : 0xFFA3A3A3);
        }
        Hyb.text(Hyb.fit(g.getName(), nameRight - nameX), nameX, y + 6, 0xFFFFFFFF);
        final int cards = g.getNodes()
            .size(), drawers = g.getDrawers()
                .size();
        final int count = g.tasks.size();
        final String size = tasks ? count + (count == 1 ? " task" : " tasks")
            : cards + (cards == 1 ? " card" : " cards") + " · " + drawers + (drawers == 1 ? " drawer" : " drawers");
        Hyb.text(Hyb.fit(size, x + w - 6 - (x + 34)), x + 34, y + 17, 0xFF8A8C94);
        // The first line of its description, when it has one.
        final String blurb = g.getDescription()
            .split("\\R", 2)[0].trim();
        if (g.hasRecoveryData()) Hyb.text(Hyb.fit("Damaged slot · original kept", w - 40), x + 34, y + 27, Hyb.GOLD);
        else if (!blurb.isEmpty()) Hyb.text(Hyb.fit(blurb, x + w - 6 - (x + 34)), x + 34, y + 27, Hyb.MUTED);
        final String when = g.getLastOpen() > 0 ? "last open " + agoMs(g.getLastOpen()) : "not opened yet";
        Hyb.text(when, x + 6, y + TILE_H - 13, Hyb.MUTED);
        hits.add(new Hit(Kind.MY_TILE, x, y, x + w, y + TILE_H, slot));
    }

    /** A plan's face: its icon, else the first thing it makes into a drawer, else what its cards make. */
    @Nullable
    private Object planFace(final Graph g) {
        final String key = faceKey(g);
        if (key == null || key.isEmpty()) return null;
        final String cacheKey = "plan:" + key;
        if (icons.containsKey(cacheKey)) return icons.get(cacheKey);
        final Object stack = Resources.isFluid(key) ? Resources.fluid(key) : Resources.item(key);
        icons.put(cacheKey, stack);
        return stack;
    }

    /** Opens one of your plans in a tab, back on the board. */
    private void openPlan(final int slot) {
        session.switchSlot(slot);
        close.run();
    }

    private void planMenu(final int slot, final Hit hit) {
        final Graph g = Plan.getInstance()
            .getGraphs()
            .get(slot);
        final int sx = getArea().x + hit.x0() + 8, sy = getArea().y + hit.y0() + 20;
        final List<PickList.Entry> rows = new ArrayList<>();
        rows.add(
            PickList.Entry.of(
                "Open",
                () -> openPlan(
                    session.slots()
                        .indexOf(g))));
        rows.add(
            PickList.Entry.of(
                "Rename",
                () -> Popup.open(
                    getPanel(),
                    com.gtnhplanner.ui.popup.TextPopup.create(
                        "Plan name",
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
                "Edit description",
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
                "Copy plan code",
                "to paste or share",
                Hyb.INK,
                false,
                () -> session.copyPlan(
                    session.slots()
                        .indexOf(g))));
        rows.add(PickList.Entry.of("Make a copy", () -> {
            session.copySlot(
                session.slots()
                    .indexOf(g));
            close.run();
        }));
        rows.add(
            new PickList.Entry(
                null,
                "Delete plan",
                "",
                Hyb.RED_INK,
                false,
                () -> session.confirmDelete(
                    session.slots()
                        .indexOf(g),
                    getPanel(),
                    sx,
                    sy)));
        Popup.open(getPanel(), PickList.popup("gtnhplanner_my_plan", null, rows, false, 150), sx, sy);
    }

    /** A plan's face as its tile shows it: its icon, else the first thing it makes into a drawer or its cards make. */
    @Nullable
    public static String faceKey(final Graph g) {
        if (g.getIcon() != null) return g.getIcon();
        for (final Drawer d : g.getDrawers()) if (d.getKind() == Drawer.Kind.PRODUCT) return d.getResourceKey();
        for (final Node n : g.getNodes()) {
            for (final Port<?> p : n.outputs) {
                final String k = Resources.key(p);
                if (!k.isEmpty() && !Resources.isPower(k)) return k;
            }
        }
        return null;
    }

    // endregion

    // region Input

    @Override
    public Result onMousePressed(final int mouseButton) {
        if (mouseButton == 0 && isHovering() && bar.contains(localX(), localY())) {
            scroll = bar.press(localY(), scroll);
            return Result.SUCCESS;
        }
        final Hit hit = hitAt(lastHits);
        if (hit == null) return Result.IGNORE;
        if (mouseButton == 1 && hit.kind() == Kind.MY_TILE) {
            Hyb.click();
            planMenu((Integer) hit.data(), hit);
            return Result.SUCCESS;
        }
        if (mouseButton != 0) return Result.SUCCESS;
        Hyb.click();
        switch (hit.kind()) {
            case CLOSE -> {
                if (Plan.getInstance()
                    .hasOpenTab()) close.run();
            }
            case MY_TILE -> openPlan((Integer) hit.data());
            case NEW_TILE -> {
                session.addSlot();
                close.run();
            }
            case MY_SORT -> {
                final List<PickList.Entry> rows = new ArrayList<>();
                for (final Plan.Sort s : Plan.Sort.values())
                    rows.add(new PickList.Entry(null, s.label, "", Hyb.INK, s == mySort, () -> mySort = s));
                dropdown("gtnhplanner_library_my_sort", rows, hit);
            }
            case MY_TIER -> {
                final List<PickList.Entry> rows = new ArrayList<>();
                rows.add(new PickList.Entry(null, "Any tier", "", Hyb.INK, myMaxTier < 0, () -> myMaxTier = -1));
                for (int i = 0; i < TIERS.length; i++) {
                    final int t = i;
                    rows.add(
                        new PickList.Entry(
                            null,
                            "Up to " + TIERS[i],
                            "",
                            Hyb.tier(TIERS[i])
                                .bg(),
                            myMaxTier == i,
                            () -> myMaxTier = t));
                }
                dropdown("gtnhplanner_library_my_tier", rows, hit);
            }
            case MY_POWER -> {
                final List<PickList.Entry> rows = new ArrayList<>();
                rows.add(new PickList.Entry(null, "Any power", "", Hyb.INK, myMaxPower < 0, () -> myMaxPower = -1));
                for (int i = 0; i < TIERS.length; i++) {
                    final int t = i;
                    rows.add(
                        new PickList.Entry(
                            null,
                            "Up to " + Fmt.compact(powerCap(i)) + " EU/t",
                            TIERS[i],
                            Hyb.INK,
                            myMaxPower == i,
                            () -> myMaxPower = t));
                }
                dropdown("gtnhplanner_library_my_power", rows, hit);
            }
            case MY_FILTERS -> {
                final List<PickList.Entry> rows = new ArrayList<>();
                if (myMaxTier >= 0) rows.add(
                    new PickList.Entry(null, "Up to " + TIERS[myMaxTier], "x", Hyb.INK, true, () -> myMaxTier = -1));
                if (myMaxPower >= 0) rows.add(
                    new PickList.Entry(
                        null,
                        "Up to " + Fmt.compact(powerCap(myMaxPower)) + " EU/t",
                        "x",
                        Hyb.INK,
                        true,
                        () -> myMaxPower = -1));
                for (final String key : myMakes) rows.add(
                    new PickList.Entry(
                        Resources.item(key),
                        "Makes " + Resources.name(key),
                        "x",
                        Hyb.INK,
                        true,
                        () -> myMakes.remove(key)));
                for (final String key : myTakes) rows.add(
                    new PickList.Entry(
                        Resources.item(key),
                        "Takes " + Resources.name(key),
                        "x",
                        Hyb.INK,
                        true,
                        () -> myTakes.remove(key)));
                rows.add(new PickList.Entry(null, "Clear all", "", Hyb.INK, false, () -> {
                    myMaxTier = -1;
                    myMaxPower = -1;
                    myMakes.clear();
                    myTakes.clear();
                }));
                dropdown("gtnhplanner_library_my_filters", rows, hit);
            }
            case MY_MAKES -> resourceMenu(myMakes, true, hit);
            case MY_TAKES -> resourceMenu(myTakes, false, hit);
        }
        return Result.SUCCESS;
    }

    /**
     * The My plans filter keys, right to left from {@code right}, leaving 110 px for the search box. A filter that is
     * set always shows (its short label when the long does not fit); unset ones show while there is room; if the set
     * ones cannot all show, one "Filters (N)" key lists them to clear. Returns the new right edge.
     */
    private int myFilterKeys(final int x, int right, final Hit hover) {
        final Kind[] kinds = { Kind.MY_TIER, Kind.MY_POWER, Kind.MY_MAKES, Kind.MY_TAKES };
        final boolean[] set = { myMaxTier >= 0, myMaxPower >= 0, !myMakes.isEmpty(), !myTakes.isEmpty() };
        final String[] unsetLabels = { "Any tier", "Any power", "Makes", "Takes" };
        final String[] longLabels = { myMaxTier < 0 ? "" : "Up to " + TIERS[myMaxTier],
            myMaxPower < 0 ? "" : "Up to " + Fmt.compact(powerCap(myMaxPower)) + " EU/t", "Makes " + myMakes.size(),
            "Takes " + myTakes.size() };
        final String[] shortLabels = { myMaxTier < 0 ? "" : TIERS[myMaxTier],
            myMaxPower < 0 ? "" : Fmt.compact(powerCap(myMaxPower)), "M " + myMakes.size(), "T " + myTakes.size() };
        int active = 0;
        for (final boolean b : set) if (b) active++;
        if (active == 0) {
            for (int i = 0; i < 4; i++) {
                if (right - x - Hyb.width(unsetLabels[i]) - 18 < 110) break;
                right = key(right, unsetLabels[i], kinds[i], hover) - 4;
            }
            return right;
        }
        final int room = right - x - 110;
        int need = 0, needShort = 0;
        for (int i = 0; i < 4; i++) if (set[i]) {
            need += Hyb.width(longLabels[i]) + 22;
            needShort += Hyb.width(shortLabels[i]) + 22;
        }
        if (needShort > room) {
            final String label = "Filters (" + active + ")";
            return key(right, label, Kind.MY_FILTERS, hover) - 8;
        }
        final boolean longs = need <= room;
        int left = room - (longs ? need : needShort);
        for (int i = 0; i < 4; i++) {
            if (set[i]) {
                right = key(right, longs ? longLabels[i] : shortLabels[i], kinds[i], hover) - 4;
            } else {
                final int w = Hyb.width(unsetLabels[i]) + 22;
                if (w > left) continue;
                left -= w;
                right = key(right, unsetLabels[i], kinds[i], hover) - 4;
            }
        }
        return right;
    }

    /** The EU/t a tier tops out at: the most a plan may draw to pass a power filter of that tier. */
    private static double powerCap(final int tier) {
        return 8L << (2 * tier);
    }

    /**
     * The resources the player's plans make (or take), to tick in or out of a My plans filter; the ones chosen show
     * even when no plan has them any more.
     */
    private void resourceMenu(final java.util.Set<String> chosen, final boolean makes, final Hit hit) {
        final java.util.TreeMap<String, String> found = new java.util.TreeMap<>();
        for (final Graph g : Plan.getInstance()
            .getGraphs()) {
            final com.gtnhplanner.data.flowchart.PlanStats st = g.getStats();
            if (st != null)
                for (final String key : makes ? st.makes() : st.takes()) found.put(Resources.name(key), key);
        }
        for (final String key : chosen) found.put(Resources.name(key), key);
        final List<PickList.Entry> rows = new ArrayList<>();
        rows.add(new PickList.Entry(null, "Any", "", Hyb.INK, chosen.isEmpty(), chosen::clear));
        for (final Map.Entry<String, String> e : found.entrySet()) {
            final String key = e.getValue();
            rows.add(
                new PickList.Entry(
                    Resources.item(key),
                    e.getKey(),
                    "",
                    Hyb.INK,
                    chosen.contains(key),
                    () -> { if (!chosen.remove(key)) chosen.add(key); }));
        }
        dropdown(makes ? "gtnhplanner_library_my_makes" : "gtnhplanner_library_my_takes", rows, hit, true);
    }

    private void dropdown(final String name, final List<PickList.Entry> rows, final Hit hit) {
        dropdown(name, rows, hit, false);
    }

    private void dropdown(final String name, final List<PickList.Entry> rows, final Hit hit, final boolean filterable) {
        Popup.open(
            getPanel(),
            PickList.popup(name, null, rows, filterable, hit.x1() - hit.x0(), 16),
            getArea().x + hit.x0(),
            getArea().y + hit.y1() + 2);
    }

    /** Esc closes the library: nothing here takes it first. */
    public boolean escape() {
        return false;
    }

    @Override
    public void onMouseDrag(final int mouseButton, final long timeSinceClick) {
        if (bar.dragging()) scroll = bar.drag(localY());
    }

    @Override
    public boolean onMouseRelease(final int mouseButton) {
        return bar.release();
    }

    @Override
    public boolean onMouseScroll(final UpOrDown direction, final int amount) {
        final Hit hit = hitAt(lastHits);
        if (hit != null && hit.y1() <= HEAD_H) return true;
        scroll = Math.max(0, scroll + (direction == UpOrDown.UP ? -1 : 1) * (TILE_H + GAP));
        return true;
    }

    private List<String> tip(final Hit hit) {
        return switch (hit.kind()) {
            case CLOSE -> List.of("Back to the board (Esc)");
            case MY_TILE -> List.of(
                Plan.getInstance()
                    .getGraphs()
                    .get((Integer) hit.data())
                    .getName(),
                "§7Right-click to rename, copy or delete");
            case NEW_TILE -> List.of("New plan");
            default -> List.of();
        };
    }

    // endregion

    // region Helpers

    @Nullable
    private Hit hitAt(final List<Hit> from) {
        if (!isHovering()) return null;
        final int x = localX(), y = localY();
        for (int i = from.size() - 1; i >= 0; i--) if (from.get(i)
            .contains(x, y)) return from.get(i);
        return null;
    }

    private int localX() {
        return getContext().getAbsMouseX() - getArea().x;
    }

    private int localY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    @Override
    public boolean canHover() {
        return true;
    }

    /** "5m ago" and so on, from a time in ms since the epoch. */
    private static String agoMs(final long ms) {
        return ago(
            java.time.Instant.ofEpochMilli(ms)
                .atOffset(java.time.ZoneOffset.UTC)
                .toString());
    }

    /** "5m ago", "3h ago", "12d ago" from an ISO time. */
    private static String ago(final String iso) {
        try {
            final Duration d = Duration.between(OffsetDateTime.parse(iso), OffsetDateTime.now());
            final long m = Math.max(0, d.toMinutes());
            if (m < 60) return m + "m ago";
            if (m < 60 * 24) return m / 60 + "h ago";
            if (m < 60 * 24 * 60) return m / (60 * 24) + "d ago";
            return m / (60 * 24 * 30) + "mo ago";
        } catch (final RuntimeException e) {
            return "";
        }
    }

    // endregion
}
