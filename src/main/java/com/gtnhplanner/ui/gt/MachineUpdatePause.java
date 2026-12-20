package com.gtnhplanner.ui.gt;

import java.lang.reflect.Method;

/** Suppress GregTech updates only on the thread building a preview, preserving an outer pause. */
final class MachineUpdatePause implements AutoCloseable {

    private final Object manager;
    private final Method resume;

    // In GTNH 2.9.3 the static methods on RunnableMachineUpdate moved to a manager on the GT proxy.
    // Only the absence of the getter identifies the old API. A failed manager call must abort the preview.
    MachineUpdatePause(Object proxy, Class<?> legacy) {
        try {
            Method getter;
            try {
                getter = proxy.getClass()
                    .getMethod("getRunnableUpdateManager");
            } catch (NoSuchMethodException oldPack) {
                getter = null;
            }
            manager = getter == null ? null : getter.invoke(proxy);
            Class<?> owner = getter == null ? legacy : manager.getClass();
            if ((boolean) owner.getMethod("isCurrentThreadEnabled")
                .invoke(manager)) {
                resume = owner.getMethod("setCurrentThreadEnabled", boolean.class);
                resume.invoke(manager, false);
            } else {
                resume = null;
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot pause GregTech machine updates", e);
        }
    }

    @Override
    public void close() {
        if (resume == null) return;
        try {
            resume.invoke(manager, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot restore GregTech machine updates", e);
        }
    }
}
