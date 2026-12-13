package com.gtnhplanner.harness;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.init.Bootstrap;
import net.minecraft.launchwrapper.LaunchClassLoader;

import cpw.mods.fml.common.Loader;

/** A private vanilla registry for tests that need real NEI stacks and Forge fluids. FML requires LaunchWrapper. */
public final class ForgeTest {

    private static final LaunchClassLoader GAME = start();

    private ForgeTest() {}

    private static LaunchClassLoader start() {
        try {
            final List<URL> urls = new ArrayList<>();
            for (String path : System.getProperty("java.class.path")
                .split(File.pathSeparator))
                urls.add(
                    new File(path).toURI()
                        .toURL());
            final LaunchClassLoader game = new LaunchClassLoader(urls.toArray(new URL[0]));
            game.addClassLoaderExclusion("org.junit.");
            game.loadClass(Loader.class.getName())
                .getMethod("injectData", Object[].class)
                .invoke(
                    null,
                    (Object) new Object[] { "7", "10", "99", "99", "1.7.10", "9.05", new File("."), List.of() });
            game.loadClass(Bootstrap.class.getName())
                .getMethod("func_151354_b")
                .invoke(null);
            // The first ore registration initializes FML's logger, which normally redirects both streams.
            final var side = game.loadClass("cpw.mods.fml.relauncher.FMLRelaunchLog")
                .getDeclaredField("side");
            side.setAccessible(true);
            side.set(
                null,
                side.getType()
                    .getField("CLIENT")
                    .get(null));
            final var out = System.out;
            final var err = System.err;
            try {
                Class.forName("net.minecraftforge.oredict.OreDictionary", true, game);
            } finally {
                System.setOut(out);
                System.setErr(err);
            }
            return game;
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** Only JDK interfaces cross the loader boundary. All game objects stay in the fixture. */
    public static <T> T fixture(Class<? extends T> fixture, Class<T> api) {
        try {
            return api.cast(
                GAME.loadClass(fixture.getName())
                    .getConstructor()
                    .newInstance());
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** For a fixture that requires a registry without items registered by earlier tests. */
    public static void runIsolated(Class<? extends Runnable> fixture) {
        try (LaunchClassLoader game = start()) {
            Runnable.class.cast(
                game.loadClass(fixture.getName())
                    .getConstructor()
                    .newInstance())
                .run();
        } catch (ReflectiveOperationException | java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    public static void run(Class<? extends Runnable> fixture) {
        fixture(fixture, Runnable.class).run();
    }
}
