package com.gtnhplanner.ui.drawer;

import static com.gtnhplanner.ui.BoardText.tr;

import java.util.List;
import java.util.Objects;

import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.widget.IFocusedWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Stencil;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtnhplanner.data.flowchart.Drawer;
import com.gtnhplanner.data.flowchart.balancer.DrawerReadout;
import com.gtnhplanner.ui.BoardSession;
import com.gtnhplanner.ui.HoverScope;
import com.gtnhplanner.ui.PlannerSettings;
import com.gtnhplanner.ui.card.CardModel;
import com.gtnhplanner.ui.popup.InlineNumber;
import com.gtnhplanner.ui.popup.Popup;
import com.gtnhplanner.ui.theme.Fmt;
import com.gtnhplanner.ui.theme.Hyb;

/** A live list of the buffer's branches. Each edit names its original port, never its position in the list. */
final class BufferSplit extends Widget<BufferSplit> implements Interactable, IFocusedWidget {

    private static final int PAD = 6, ROW = 18, HEADER = 32, FIRST = HEADER + ROW, FOOT = 28;
    private static final int WEIGHT = 58, ACTUAL = 72;
    private final BoardSession session;
    private final Drawer drawer;
    private final Popup popup;
    private final int visible;
    private final InlineNumber edit = new InlineNumber();
    private int scroll;
    private Drawer.Held hovered;

    static void open(BoardSession session, Drawer drawer) {
        if (!drawer.isBuffer() || session.graph() == null
            || session.graph()
                .getDrawer(drawer.getId()) != drawer)
            return;
        int[] room = Popup.room(session.panel());
        int w = Math.min(314, room[2] - 4);
        int rows = Math.min(
            drawer.held()
                .size(),
            Math.max(1, (room[3] - 4 - 2 * PAD - FIRST - FOOT) / ROW));
        int h = FIRST + ROW * rows + FOOT + 2 * PAD;
        Popup popup = new Popup("gtnhplanner_buffer_split", w, h);
        popup.child(
            new BufferSplit(session, drawer, rows, popup).pos(PAD, PAD)
                .size(w - 2 * PAD, h - 2 * PAD));
        Popup.openCentred(session.panel(), popup, 0.5f);
    }

    private BufferSplit(BoardSession session, Drawer drawer, int visible, Popup popup) {
        this.popup = popup;
        this.session = session;
        this.drawer = drawer;
        this.visible = visible;
    }

    private boolean current() {
        return drawer.isBuffer() && session.graph() != null
            && session.graph()
                .getDrawer(drawer.getId()) == drawer;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!current()) {
            edit.cancel();
            popup.closeIfOpen();
        }
    }

    @Override
    public void dispose() {
        session.setBufferHover(HoverScope.NONE);
        super.dispose();
    }

    @Override
    public boolean canHover() {
        return true;
    }

    private int mouseY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    private boolean overReset() {
        return isHovering() && mouseY() < 15 && getContext().getAbsMouseX() - getArea().x >= getArea().width - ACTUAL;
    }

    /** The fixed retention row is -1. Everything outside the table is -2. */
    private int row() {
        int y = mouseY();
        if (!isHovering() || y < HEADER || y >= FIRST + visible * ROW) return -2;
        return y < FIRST ? -1 : scroll + (y - FIRST) / ROW;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        DrawerModel model = session.drawerModel(drawer.getId());
        if (!current() || model == null) return;
        int w = getArea().width, x = w - ACTUAL - WEIGHT;
        Hyb.text(Hyb.fitWords(tr("buffer.menu") + " · " + model.label, w - ACTUAL - 4), 2, 4, Hyb.INK);
        Hyb.rect(w - ACTUAL, 0, ACTUAL, 15, overReset() ? Hyb.KEY_HOVER : Hyb.KEY);
        Hyb.textCentered(Hyb.fitWords(tr("buffer.reset"), ACTUAL - 4), w - ACTUAL / 2, 4, Hyb.INK);
        Hyb.textCentered(Hyb.fitWords(tr("buffer.weight"), WEIGHT - 4), x + WEIGHT / 2, 20, Hyb.MUTED);
        Hyb.textRight(Hyb.fitWords(tr("buffer.actual"), ACTUAL - 6), w - 5, 20, Hyb.MUTED);
        Hyb.rect(0, HEADER - 2, w, 1, Hyb.RING);

        List<Drawer.Held> links = drawer.held();
        scroll = Math.min(scroll, Math.max(0, links.size() - visible));
        int mouse = row();
        Drawer.Held over = mouse >= 0 && mouse < links.size() ? links.get(mouse) : null;
        if (!Objects.equals(hovered, over)) {
            hovered = over;
            session.setBufferHover(over == null ? HoverScope.NONE : HoverScope.ofLink(drawer, over.link()));
        }
        DrawerReadout rates = session.currentDrawerRates();
        drawRow(context, model, rates, null, HEADER, mouse == -1, 0);
        for (int r = 0; r < visible && r + scroll < links.size(); r++) {
            int i = r + scroll;
            Drawer.Held held = links.get(i);
            int number = 1 + i
                - (held.input() ? drawer.getLinks()
                    .size() : 0);
            drawRow(context, model, rates, held, FIRST + r * ROW, i == mouse, number);
        }
        int bottom = FIRST + visible * ROW;
        if (links.size() > visible) {
            int thumb = Math.max(6, ROW * visible * visible / links.size());
            Hyb.rect(w - 2, FIRST + (ROW * visible - thumb) * scroll / (links.size() - visible), 2, thumb, Hyb.MUTED);
        }
        Hyb.rect(0, bottom + 1, w, 1, Hyb.RING);
        Hyb.text(Hyb.fitWords(tr("buffer.rule"), w - 4), 2, bottom + 6, Hyb.INK);
        String hint = PlannerSettings.scrollChangesValues() ? tr("buffer.wheel") : tr("buffer.hint");
        Hyb.text(Hyb.fitWords(hint, w - 4), 2, bottom + 18, Hyb.MUTED);
    }

    private void drawRow(ModularGuiContext context, DrawerModel model, DrawerReadout rates, Drawer.Held held, int y,
        boolean hot, int number) {
        int w = getArea().width, x = w - ACTUAL - WEIGHT;
        if (hot) Hyb.rect(0, y, w - 2, ROW, Hyb.MENU_HOVER);
        String setting, actual = "–";
        int ink = Hyb.GOLD;
        if (held == null) {
            Hyb.text(Hyb.fitWords(tr("buffer.retain"), x - 6), 2, y + 5, Hyb.INK);
            setting = Fmt.compact(drawer.getRetainedPercent()) + "%";
            if (rates != null) actual = model.rate(rates.retainedRate(drawer.getId()), session.rateUnit());
        } else {
            Drawer.Link link = held.link();
            CardModel card = session.model(link.nodeId());
            String side = held.input() ? tr("buffer.to", number) : tr("buffer.from", number);
            Hyb.text(side, 2, y + 5, held.input() ? Hyb.PRODUCT_INK : Hyb.SOURCE_INK);
            int left = 7 + Hyb.width(side);
            if (card != null) {
                Hyb.item(card.machineStack, left, y + 2, 14, context.getCurrentDrawingZ());
                Hyb.text(Hyb.fitWords(card.machineName, x - left - 22), left + 17, y + 5, Hyb.INK);
            }
            if (link.weight() == null) ink = Hyb.MUTED;
            setting = DrawerModel.weightLabel(drawer, held);
            if (rates != null) actual = model.rate(DrawerModel.branchRate(drawer, held, rates), session.rateUnit());
        }
        if (edit.editing(key(held))) {
            Stencil.apply(x, y, WEIGHT, ROW, context);
            edit.drawBox(x, y + 1, WEIGHT, ROW - 2, y + 5);
            Stencil.remove();
        } else {
            Hyb.rect(x, y + 1, WEIGHT, ROW - 2, hot ? Hyb.KEY_HOVER : Hyb.KEY);
            Hyb.textCentered(Hyb.fit(setting, WEIGHT - 4), x + WEIGHT / 2, y + 5, ink);
        }
        Hyb.textRight(Hyb.fit(actual, ACTUAL - 8), w - 5, y + 5, Hyb.INK);
    }

    private static String key(Drawer.Held held) {
        return held == null ? "retain" : (held.input() ? "to:" : "from:") + held.link();
    }

    @Override
    public Result onMousePressed(int button) {
        if (!current()) return Result.SUCCESS;
        edit.commit();
        if (button == 0 && overReset()) {
            reset(session, drawer);
            return Result.SUCCESS;
        }
        int i = row();
        List<Drawer.Held> links = drawer.held();
        if (i == -2 || i >= links.size()) return Result.SUCCESS;
        Drawer.Held held = i < 0 ? null : links.get(i);
        if (button == 2) change(held, null);
        else if (button == 0) {
            Double value = held == null ? Double.valueOf(drawer.getRetainedPercent())
                : held.link()
                    .weight();
            edit.start(
                key(held),
                value == null ? 0 : value,
                v -> change(
                    held,
                    edit.text()
                        .isBlank() ? null : v));
            if (value != null && value == 0) edit.setText("0");
            getContext().focus(this);
        }
        return Result.SUCCESS;
    }

    private void change(Drawer.Held held, Double value) {
        change(held, value, false);
    }

    private void change(Drawer.Held held, Double value, boolean wheel) {
        if (!current()) return;
        Runnable apply;
        if (held == null) {
            double percent = value == null ? 0 : Math.min(100, value);
            if (drawer.getRetainedPercent() == percent) return;
            apply = () -> drawer.setRetainedPercent(percent);
        } else {
            if (Objects.equals(
                value,
                held.link()
                    .weight()))
                return;
            List<Drawer.Link> side = held.input() ? drawer.getTakers() : drawer.getLinks();
            if (side.stream()
                .noneMatch(link -> link == held.link())) return;
            apply = () -> drawer.setWeight(held.link(), held.input(), value);
        }
        if (wheel) session.live(apply, null);
        else {
            session.edit(apply);
            Hyb.click();
        }
    }

    static void reset(BoardSession session, Drawer drawer) {
        if (!DrawerModel.splitActive(drawer)) return;
        session.edit(() -> {
            for (Drawer.Held h : drawer.held()) drawer.setWeight(h.link(), h.input(), null);
            drawer.setRetainedPercent(0);
        });
        Hyb.click();
    }

    static double step(Double value, boolean retention, int delta) {
        double start = value != null ? value : retention ? 0 : 1;
        double next = Math.max(0, start + delta);
        return retention ? Math.min(100, next) : next;
    }

    @Override
    public boolean onMouseScroll(UpOrDown direction, int amount) {
        if (!current()) return true;
        edit.commit();
        int x = getContext().getAbsMouseX() - getArea().x;
        int right = getArea().width - ACTUAL;
        int i = row();
        if (PlannerSettings.scrollChangesValues() && x >= right - WEIGHT && x < right && i >= -1) {
            var links = drawer.held();
            if (i >= links.size()) return true;
            Drawer.Held held = i == -1 ? null : links.get(i);
            Double value = held == null ? Double.valueOf(drawer.getRetainedPercent())
                : held.link()
                    .weight();
            int by = net.minecraft.client.gui.GuiScreen.isShiftKeyDown() ? 100
                : net.minecraft.client.gui.GuiScreen.isCtrlKeyDown() ? 10 : 1;
            change(held, step(value, held == null, direction == UpOrDown.UP ? by : -by), true);
            return true;
        }
        int max = drawer.held()
            .size() - visible;
        scroll = Math.max(0, Math.min(max, scroll + (direction == UpOrDown.UP ? -1 : 1)));
        return true;
    }

    @Override
    public boolean isFocused() {
        return edit.active();
    }

    @Override
    public void onFocus(ModularGuiContext context) {}

    @Override
    public void onRemoveFocus(ModularGuiContext context) {
        edit.commit();
    }

    @Override
    public Result onKeyPressed(char typed, int code) {
        if (!edit.active()) return Result.IGNORE;
        edit.keyPressed(typed, code);
        if (!edit.active()) getContext().removeFocus();
        return Result.SUCCESS;
    }
}
