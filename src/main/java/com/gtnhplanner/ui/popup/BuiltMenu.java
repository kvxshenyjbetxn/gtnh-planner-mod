package com.gtnhplanner.ui.popup;

import java.util.ArrayList;
import java.util.List;

import com.gtnhplanner.data.flowchart.Graph;
import com.gtnhplanner.data.flowchart.Node;
import com.gtnhplanner.ui.BoardSession;
import com.gtnhplanner.ui.sound.Sfx;
import com.gtnhplanner.ui.theme.Hyb;
import com.gtnhplanner.ui.world.PlanOverlay;
import com.gtnhplanner.ui.world.WorldLinks;

/**
 * A placed card's Built row (its place menu): says whether a placed machine is built when the plan over the world
 * guesses wrong. One placement opens the three choices; several open a list of them first.
 */
public final class BuiltMenu {

    private BuiltMenu() {}

    /** The row's words: "Built: Auto", "Built: Yes", "Built: No", or "Built: Mixed" over several that differ. */
    public static String row(final Node node) {
        int state = -1;
        for (final int[] l : node.worldLinks) {
            final int s = WorldLinks.built(l);
            if (state >= 0 && s != state) return "Built: Mixed";
            state = s;
        }
        return "Built: " + switch (Math.max(0, state)) {
            case WorldLinks.BUILT_YES -> "Yes";
            case WorldLinks.BUILT_NO -> "No";
            default -> "Auto";
        };
    }

    /** What one placement says, with what Auto finds there now when the chunk is loaded. */
    private static String say(final Node node, final int[] link) {
        return switch (WorldLinks.built(link)) {
            case WorldLinks.BUILT_YES -> "Built";
            case WorldLinks.BUILT_NO -> "Not built";
            default -> {
                final Boolean found = PlanOverlay.detect(node, link);
                yield found == null ? "Auto" : found ? "Auto (built)" : "Auto (not built)";
            }
        };
    }

    /** Opens the choices: for the card's one placement, else the list of its placements. */
    public static void open(final BoardSession session, final Node node, final int sx, final int sy) {
        if (node.worldLinks.isEmpty()) return;
        if (node.worldLinks.size() == 1) {
            choices(session, node, node.worldLinks.get(0), sx, sy);
            return;
        }
        final List<PickList.Entry> rows = new ArrayList<>();
        for (int i = 0; i < node.worldLinks.size(); i++) {
            final int[] link = node.worldLinks.get(i);
            rows.add(
                new PickList.Entry(
                    null,
                    "#" + (i + 1) + "  " + link[1] + " " + link[2] + " " + link[3],
                    say(node, link),
                    Hyb.INK,
                    false,
                    () -> choices(session, node, link, sx, sy)));
        }
        Popup
            .open(session.panel(), PickList.popup("gtnhplanner_built_list", "WHICH MACHINE", rows, false, 150), sx, sy);
    }

    private static void choices(final BoardSession session, final Node node, final int[] link, final int sx,
        final int sy) {
        final Graph graph = session.graph();
        final int now = WorldLinks.built(link);
        final List<PickList.Entry> rows = new ArrayList<>();
        final String[] words = { "Auto (detect)", "Built", "Not built" };
        for (int state = 0; state < words.length; state++) {
            final int pick = state;
            rows.add(new PickList.Entry(null, words[state], "", Hyb.INK, state == now, () -> {
                if (pick != WorldLinks.built(link)) {
                    Sfx.ADJUST.play();
                    WorldLinks.setBuilt(graph, node, link[0], link[1], link[2], link[3], pick);
                }
            }));
        }
        Popup.open(session.panel(), PickList.popup("gtnhplanner_built", "IS IT BUILT", rows, false, 150), sx, sy);
    }
}
