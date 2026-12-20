package com.gtnhplanner.ui.gt;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Variable;

import com.gtnhplanner.data.flowchart.OrderKeys;
import com.gtnhplanner.power.PowerSetting;
import com.gtnhplanner.ui.card.PowerTiles;

/** Runs in the same loader as the packaged mod, without starting Minecraft. */
public final class Smoke {

    public static void run() throws Exception {
        // This pattern switch used to compile successfully but fail at the first card on Java 21.
        PowerSetting.Toggle toggle = new PowerSetting.Toggle("active", "Active", true);
        if (!"1".equals(PowerTiles.value(toggle, Collections.emptyMap()))
            || !"0".equals(PowerTiles.step(toggle, Collections.emptyMap(), -1))) throw new AssertionError("Power tile");

        List<String> keys = OrderKeys.sequence(5);
        String between = OrderKeys.between(keys.get(1), keys.get(2));
        if (between.compareTo(keys.get(1)) <= 0 || between.compareTo(keys.get(2)) >= 0)
            throw new AssertionError("Task order");

        ExpressionsBasedModel model = new ExpressionsBasedModel();
        try {
            Variable machines = model.newVariable("machines").lower(0).integer(true).weight(1);
            model.newExpression("target").set(machines, 3).lower(10);
            if (model.minimise().doubleValue(0) != 4) throw new AssertionError("Integer solve");
        } finally {
            model.dispose();
        }
        checkPreview();
    }

    // The real client proxy needs Forge. Use its declared API to select the pack's real update implementation.
    private static void checkPreview() throws Exception {
        ClassLoader loader = Smoke.class.getClassLoader();
        Class<?> legacy = Class.forName("gregtech.api.threads.RunnableMachineUpdate", false, loader);
        Class<?> proxyType = Class.forName("gregtech.common.GTProxy", false, loader);
        Method getter;
        try {
            getter = proxyType.getMethod("getRunnableUpdateManager");
        } catch (NoSuchMethodException earlierPack) {
            getter = null;
        }
        Class<?> owner = getter == null ? legacy : getter.getReturnType();
        Object manager = getter == null ? null : owner.getConstructor().newInstance();
        Object proxy = getter == null ? new Object() : new Proxy(manager);
        Method enabled = owner.getMethod("isCurrentThreadEnabled");
        owner.getMethod("setCurrentThreadEnabled", boolean.class).invoke(manager, true);
        try (MachineUpdatePause outer = new MachineUpdatePause(proxy, legacy)) {
            try (MachineUpdatePause inner = new MachineUpdatePause(proxy, legacy)) {
                if ((boolean) enabled.invoke(manager)) throw new AssertionError("Preview did not pause updates");
            }
            if ((boolean) enabled.invoke(manager)) throw new AssertionError("Lost outer pause");
            throw new IOException("Simulated preview failure");
        } catch (IOException expected) {
            if (expected.getSuppressed().length != 0) throw expected;
        }
        if (!(boolean) enabled.invoke(manager)) throw new AssertionError("Updates not restored");
    }

    public static final class Proxy {
        private final Object manager;

        Proxy(Object manager) {
            this.manager = manager;
        }

        public Object getRunnableUpdateManager() {
            return manager;
        }
    }
}
