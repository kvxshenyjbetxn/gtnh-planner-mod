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
    private View moving;
    private Runnable rollback;

    void beginMove(View view, Runnable cancel) {
        settle();
        moving = view;
        rollback = cancel;
    }

    void endMove(View view) {
        if (moving == view) {
            moving = null;
            rollback = null;
        }
    }

    void cancelMove(View view) {
        if (moving == view) cancelMove();
    }

    void cancelMove() {
        if (moving == null) return;
        Runnable cancel = rollback;
        endMove(moving);
        cancel.run();
    }

    private SolveService.Result announced;
    private Graph runningOf;
    private boolean running;

    void attach(View view) {
        views.add(view);
        if (solver == null) solver = new SolveService();
    }

    void detach(View view) {
        if (!views.remove(view)) return;
        if (moving == view) cancelMove();
        if (spinning == view) settle();
        if (views.isEmpty()) close();
    }

    boolean primary(View view) {
        // F7 can leave every view detached. Only one may publish the world/minimap camera.
        for (View candidate : views) if (!candidate.detached()) return candidate == view;
        return !views.isEmpty() && views.iterator()
            .next() == view;
    }

    void spin(View view) {
        if (spinning != view) settle();
        spinning = view;
    }

    void settle() {
        cancelMove();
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

    /** Both windows can be first to observe a new result. Sound the relay once per stopped → running change. */
    boolean started(Graph graph, boolean now) {
        boolean started = runningOf == graph && now && !running;
        runningOf = graph;
        running = now;
        return started;
    }

    @Override
    public void close() {
        settle();
        views.clear();
        if (solver != null) solver.close();
        solver = null;
        announced = null;
        runningOf = null;
    }
}
