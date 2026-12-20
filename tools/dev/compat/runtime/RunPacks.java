import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** Java 8 launcher. Only the platform classes are shared across packs. */
public final class RunPacks {

    public static void main(String[] args) throws Exception {
        String mode = args[0];
        int java = Integer.parseInt(System.getProperty("java.specification.version").replace("1.", ""));
        if (java != Integer.parseInt(args[1])) throw new IllegalStateException("Expected Java " + args[1] + ", got " + java);
        if (args.length < 6) throw new IllegalArgumentException("No supported packs for Java " + java);
        File jar = new File(args[2]);
        boolean link = mode.equals("link");
        if (!link && !mode.equals("smoke")) throw new IllegalArgumentException(mode);
        int failed = 0;
        Thread thread = Thread.currentThread();
        ClassLoader parent = thread.getContextClassLoader();
        for (int i = 4; i < args.length; i += 2) {
            String pack = args[i];
            String label = mode + " GTNH " + pack + " on Java " + java;
            List<URL> urls = new ArrayList<>();
            urls.add(jar.toURI().toURL());
            urls.add(RunPacks.class.getProtectionDomain().getCodeSource().getLocation());
            urls.add(new File(args[i + 1]).toURI().toURL());
            for (String path : Files.readAllLines(Paths.get(args[3], pack + ".cp"))) {
                File dep = new File(path);
                String name = dep.getName();
                // Use the shipped solver and the pack's own stubs, without dev classpath fallbacks.
                if (!name.startsWith("ojalgo-") && !name.startsWith("jvmdowngrader-java-api-")
                    && !name.startsWith("GTNHExtLib-")) urls.add(dep.toURI().toURL());
            }
            try (URLClassLoader loader = new URLClassLoader(urls.toArray(new URL[0]), ClassLoader.getSystemClassLoader().getParent())) {
                thread.setContextClassLoader(loader);
                if (link) {
                    JavaCheck.verify(jar, loader, java);
                } else {
                    Class.forName("com.gtnhplanner.ui.gt.Smoke", true, loader).getMethod("run").invoke(null);
                }
                System.out.println("PASS " + label);
            } catch (Throwable error) {
                System.err.println("FAIL " + label);
                error.printStackTrace();
                failed++;
            } finally {
                thread.setContextClassLoader(parent);
            }
        }
        if (failed != 0) throw new AssertionError(failed + " pack(s) failed " + mode + " on Java " + java);
    }
}
