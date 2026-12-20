package com.gtnhplanner.ui.gt;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MachineUpdatePauseTest {

    static class Legacy {

        static boolean enabled = true;

        public static boolean isCurrentThreadEnabled() {
            return enabled;
        }

        public static void setCurrentThreadEnabled(boolean value) {
            enabled = value;
        }
    }

    static class Proxy {

        final Manager manager = new Manager();

        public Manager getRunnableUpdateManager() {
            return manager;
        }
    }

    static class Manager {

        boolean enabled = true;

        public boolean isCurrentThreadEnabled() {
            return enabled;
        }

        public void setCurrentThreadEnabled(boolean value) {
            enabled = value;
        }
    }

    @Test
    void earlierPacksKeepAnOuterPause() {
        Object proxy = new Object();
        try (var outer = new MachineUpdatePause(proxy, Legacy.class)) {
            try (var inner = new MachineUpdatePause(proxy, Legacy.class)) {
                assertFalse(Legacy.enabled);
            }
            assertFalse(Legacy.enabled);
        }
        assertTrue(Legacy.enabled);
    }

    @Test
    void restoresTheManagerAfterAFailedPreview() {
        Proxy proxy = new Proxy();
        assertThrows(IllegalArgumentException.class, () -> {
            try (var ignored = new MachineUpdatePause(proxy, Object.class)) {
                assertFalse(proxy.manager.enabled);
                throw new IllegalArgumentException("Preview failed");
            }
        });
        assertTrue(proxy.manager.enabled);
        proxy.manager.enabled = false;
        try (var ignored = new MachineUpdatePause(proxy, Object.class)) {
            assertFalse(proxy.manager.enabled);
        }
        assertFalse(proxy.manager.enabled);
    }

    @Test
    void brokenManagerDoesNotFallBackToTheLegacyApi() {
        Proxy proxy = new Proxy() {

            @Override
            public Manager getRunnableUpdateManager() {
                throw new IllegalStateException("Manager unavailable");
            }
        };
        assertThrows(IllegalStateException.class, () -> new MachineUpdatePause(proxy, Legacy.class));
        assertTrue(Legacy.enabled);
    }
}
