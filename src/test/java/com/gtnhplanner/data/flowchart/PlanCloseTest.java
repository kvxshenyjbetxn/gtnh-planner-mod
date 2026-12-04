package com.gtnhplanner.data.flowchart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Closing tabs: every one can be closed, the last too, and the planner then shows the library. */
class PlanCloseTest {

    private static Plan plan(final String... names) throws ReflectiveOperationException {
        final java.lang.reflect.Constructor<Plan> constructor = Plan.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        final Plan plan = constructor.newInstance();
        for (final String name : names) plan.getGraphs()
            .add(new Graph(name));
        return plan;
    }

    @Test
    void closingTheLastTabLeavesNoneOpenAndTheActiveIndexValid() throws ReflectiveOperationException {
        final Plan plan = plan("A", "B");
        plan.setActiveIndex(1);
        plan.closeSlot(0);
        assertTrue(plan.hasOpenTab());
        plan.closeSlot(1);
        assertFalse(plan.hasOpenTab());
        assertTrue(
            plan.openSlots()
                .isEmpty());
        assertEquals(1, plan.getActiveIndex());
        assertEquals(
            2,
            plan.getGraphs()
                .size());
    }

    @Test
    void closingTheActiveTabHandsOverToTheMostRecentOther() throws ReflectiveOperationException {
        final Plan plan = plan("A", "B", "C");
        plan.setActiveIndex(2);
        plan.getGraphs()
            .get(0)
            .setLastOpen(10);
        plan.getGraphs()
            .get(1)
            .setLastOpen(20);
        plan.closeSlot(2);
        assertEquals(1, plan.getActiveIndex());
        assertTrue(
            plan.getGraphs()
                .get(1)
                .isOpen());
    }

    @Test
    void deletingTheActivePlanWithNoOtherTabOpensNothing() throws ReflectiveOperationException {
        final Plan plan = plan("A", "B", "C");
        plan.setActiveIndex(1);
        plan.closeSlot(0);
        plan.closeSlot(2);
        plan.closeSlot(1);
        plan.removeSlot(1);
        assertFalse(plan.hasOpenTab());
        assertEquals(
            2,
            plan.getGraphs()
                .size());
        assertTrue(plan.getActiveIndex() >= 0 && plan.getActiveIndex() < 2);
    }

    @Test
    void makingAClosedSlotActiveOpensIt() throws ReflectiveOperationException {
        final Plan plan = plan("A", "B");
        plan.closeSlot(0);
        plan.closeSlot(1);
        assertFalse(plan.hasOpenTab());
        plan.setActiveIndex(0);
        assertTrue(plan.hasOpenTab());
        assertEquals(java.util.List.of(0), plan.openSlots());
    }
}
