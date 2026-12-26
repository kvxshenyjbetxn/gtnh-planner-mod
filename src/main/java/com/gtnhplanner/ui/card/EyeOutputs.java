package com.gtnhplanner.ui.card;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** View state for the Eye's long output rail. Never reorder the recipe's ports or their saved indices. */
public final class EyeOutputs {

    static final int PAGE_SIZE = 5;

    private boolean expanded;
    private String query = "";
    private int offset;

    public static boolean applies(final CardModel model) {
        return "tectech:eye-of-harmony".equals(model.node.machineConfig.profileId);
    }

    void toggle() {
        expanded = !expanded;
    }

    String query() {
        return query;
    }

    boolean filter(final String text) {
        if (text.equals(query)) return false;
        query = text;
        offset = 0;
        return true;
    }

    boolean scrollTo(final int first, final Page page) {
        final int next = Math.max(0, Math.min(first, page.maxOffset()));
        if (offset == next) return false;
        offset = next;
        return true;
    }

    /** A row of -1 means that the port is hidden. The toggle and search together take one row. */
    public record Page(int[] rows, int pinnedRows, int others, int matches, int offset, boolean open) {

        int maxOffset() {
            return Math.max(0, matches - PAGE_SIZE);
        }

        public int heightInRows() {
            if (others == 0) return pinnedRows;
            return pinnedRows + 1 + (open ? Math.min(PAGE_SIZE, others) : 0);
        }
    }

    Page page(final List<CardModel.PortView> ports, final Set<Integer> targets) {
        final int[] rows = new int[ports.size()];
        Arrays.fill(rows, -1);
        int pinned = 0, others = 0, matches = 0;
        final String term = query.trim()
            .toLowerCase(Locale.ROOT);
        final int[] filtered = new int[ports.size()];
        for (final CardModel.PortView p : ports) {
            if (p.wired() || targets.contains(p.index())) {
                rows[p.index()] = pinned;
                pinned += p.hasExtra() ? 2 : 1;
            } else {
                others++;
                if (expanded && (term.isEmpty() || p.name()
                    .toLowerCase(Locale.ROOT)
                    .contains(term))) filtered[matches++] = p.index();
            }
        }
        if (expanded) {
            offset = Math.min(offset, Math.max(0, matches - PAGE_SIZE));
            for (int i = 0; i < PAGE_SIZE && offset + i < matches; i++) rows[filtered[offset + i]] = pinned + 1 + i;
        }
        return new Page(rows, pinned, others, matches, offset, expanded && others > 0);
    }
}
