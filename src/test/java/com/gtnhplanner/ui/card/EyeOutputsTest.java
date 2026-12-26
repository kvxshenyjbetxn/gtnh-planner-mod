package com.gtnhplanner.ui.card;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class EyeOutputsTest {

    private static CardModel.PortView port(int index, boolean wired, double extra) {
        final String name = switch (index) {
            case 84 -> "Molten White Dwarf Matter";
            case 83 -> "Iron Plasma";
            default -> "Dust " + index;
        };
        return new CardModel.PortView(index, true, null, null, name, 1, 10, wired, name, extra);
    }

    private static List<CardModel.PortView> ports() {
        final List<CardModel.PortView> ports = new ArrayList<>();
        for (int i = 0; i < 85; i++) ports.add(port(i, i == 84, 0));
        return ports;
    }

    @Test
    void wiredAndRatePinnedPortsStayAboveTheToggleIncludingExtraRows() {
        final EyeOutputs list = new EyeOutputs();
        final var ports = ports();
        ports.set(30, port(30, true, 2));
        final var closed = list.page(ports, Set.of(20));
        assertFalse(closed.open());
        assertEquals(82, closed.others());
        assertEquals(0, closed.rows()[20]);
        assertEquals(1, closed.rows()[30]);
        assertEquals(3, closed.rows()[84]);
        assertEquals(5, closed.heightInRows());
        assertEquals(-1, closed.rows()[0]);
        list.toggle();
        final var open = list.page(ports, Set.of(20));
        assertEquals(3, open.rows()[84]);
        assertEquals(5, open.rows()[0]);
        assertEquals(9, open.rows()[4]);
        assertEquals(-1, open.rows()[5]);
        assertEquals(10, open.heightInRows());
    }

    @Test
    void scrollingAndSearchingPreserveTheRecipeIndexAndTheConnectedAnchor() {
        final EyeOutputs list = new EyeOutputs();
        final var ports = ports();
        list.toggle();
        assertTrue(list.scrollTo(1000, list.page(ports, Set.of())));
        final var last = list.page(ports, Set.of());
        assertEquals(79, last.offset());
        assertEquals(6, last.rows()[83]);
        assertEquals(-1, last.rows()[78]);
        assertEquals(0, last.rows()[84]);
        list.filter(" IRON ");
        final var iron = list.page(ports, Set.of());
        assertEquals(0, iron.offset());
        assertEquals(1, iron.matches());
        assertEquals(2, iron.rows()[83]);
        assertEquals(0, iron.rows()[84]);
        assertEquals(last.heightInRows(), iron.heightInRows());
        ports.set(83, port(83, true, 0));
        final var wired = list.page(ports, Set.of());
        assertEquals(0, wired.matches());
        assertEquals(0, wired.rows()[83]);
        assertEquals(1, wired.rows()[84]);
        list.toggle();
        assertEquals(
            1,
            list.page(ports, Set.of())
                .rows()[84]);
    }

    @Test
    void noConnectedOutputsAndAllConnectedOutputs() {
        final EyeOutputs list = new EyeOutputs();
        final var ports = List.of(port(0, false, 0), port(1, false, 0));
        assertEquals(
            1,
            list.page(ports, Set.of())
                .heightInRows());
        list.toggle();
        final var open = list.page(ports, Set.of());
        assertEquals(3, open.heightInRows());
        assertFalse(list.scrollTo(1, open));
        final var full = list.page(ports, Set.of(0, 1));
        assertFalse(full.open());
        assertEquals(0, full.others());
        assertEquals(2, full.heightInRows());
    }
}
