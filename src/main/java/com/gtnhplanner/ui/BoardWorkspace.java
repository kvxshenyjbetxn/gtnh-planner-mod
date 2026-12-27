package com.gtnhplanner.ui;

import java.util.LinkedHashSet;
import java.util.Set;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.balancer.SolveService;

/** Client-thread ownership of a world's open views. Plan already owns the slots and their undo histories. */
final class BoardWorkspace implements AutoCloseable {

    interface View {

        boolean detached();

        boolean finishSpin(boolean now);
    }

    private final Set<View> views = new LinkedHashSet<>();
    private SolveService solver;
    private View spinning;
    private SolveService.Result announced;

    void attach(View view) {
        views.add(view);
        if (solver == null) solver = new SolveService();
    }

    void detach(View view) {
        if (!views.remove(view)) return;
        if (spinning == view) settle();
        if (views.isEmpty()) close();
    }

    boolean primary(View view) {
        return !view.detached() || views.stream()
            .allMatch(View::detached);
    }

    void spin(View view) {
        if (spinning != view) settle();
        spinning = view;
    }

    void settle() {
        if (spinning == null) return;
        View owner = spinning;
        spinning = null;
        owner.finishSpin(true);
    }

    void tick() {
        if (spinning != null && spinning.finishSpin(false)) spinning = null;
    }

    SolveService solver() {
        return solver;
    }

    SolveService.Result latest(Graph graph) {
        SolveService.Result latest = solver == null ? null : solver.latest();
        return latest != null && latest.version() == graph.solveVersion() ? latest : null;
    }

    boolean announce(SolveService.Result answer) {
        if (announced == answer) return false;
        announced = answer;
        return true;
    }

    @Override
    public void close() {
        settle();
        views.clear();
        if (solver != null) solver.close();
        solver = null;
        announced = null;
    }
}
