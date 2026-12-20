import java.io.File;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Checks the classes selected by the actual JVM, including calls in code the smoke tests never execute. */
final class JavaCheck extends ClassVisitor {

    // Same packaged bytecode and JDK for every pack in this process.
    private static final Set<String> scanned = new HashSet<>();
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

    static void verify(File file, ClassLoader loader, int java) throws Exception {
        int count = 0;
        try (JarFile jar = new JarFile(file)) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                String path = entries.nextElement().getName();
                if (!path.startsWith("com/gtnhplanner/") || !path.endsWith(".class")) continue;
                String name = path.substring(0, path.length() - 6).replace('/', '.');
                try {
                    Class<?> type = Class.forName(name, false, loader);
                    type.getDeclaredFields();
                    type.getDeclaredMethods();
                    type.getDeclaredConstructors();
                    if (!scanned.contains(path)) {
                        try (InputStream in = loader.getResourceAsStream(path)) {
                            new ClassReader(in).accept(new JavaCheck(), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                        }
                        scanned.add(path);
                    }
                    count++;
                } catch (Throwable cause) {
                    throw new AssertionError("Cannot link " + name, cause);
                }
            }
        }
        String tile = loader.getResource("com/gtnhplanner/ui/card/PowerTiles.class").toString();
        if (count == 0 || tile.contains("META-INF/versions/25/") != (java >= 25))
            throw new AssertionError("Unexpected multi-release selection: " + tile);
        System.out.println("Linked " + count + " planner classes");
    }

    private JavaCheck() {
        super(Opcodes.ASM9);
    }

    // Loading a class does not resolve method bodies. Look up direct JDK references by their exact descriptors.
    private static void check(Handle h) {
        String owner = h.getOwner();
        if (!owner.startsWith("java/") && !owner.startsWith("javax/") && !owner.startsWith("jdk/")
            && !owner.startsWith("sun/") && !owner.startsWith("com/sun/")) return;
        try {
            Class<?> type = Class.forName(owner.replace('/', '.'), false, JavaCheck.class.getClassLoader());
            String name = h.getName();
            String desc = h.getDesc();
            if (h.getTag() <= Opcodes.H_PUTSTATIC) {
                Class<?> field = MethodType.fromMethodDescriptorString("()" + desc, JavaCheck.class.getClassLoader()).returnType();
                if (h.getTag() == Opcodes.H_GETSTATIC || h.getTag() == Opcodes.H_PUTSTATIC)
                    LOOKUP.findStaticGetter(type, name, field);
                else LOOKUP.findGetter(type, name, field);
            } else {
                MethodType method = MethodType.fromMethodDescriptorString(desc, JavaCheck.class.getClassLoader());
                // Constructors invoked through super (e.g. Enum) can be protected.
                if (name.equals("<init>")) type.getDeclaredConstructor(method.parameterArray());
                else if (h.getTag() == Opcodes.H_INVOKESTATIC) LOOKUP.findStatic(type, name, method);
                else LOOKUP.findVirtual(type, name, method);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Unavailable Java API " + h, e);
        }
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] exceptions) {
        return new MethodVisitor(Opcodes.ASM9) {
            @Override
            public void visitMethodInsn(int opcode, String owner, String member, String descriptor, boolean itf) {
                check(new Handle(opcode == Opcodes.INVOKESTATIC ? Opcodes.H_INVOKESTATIC : Opcodes.H_INVOKEVIRTUAL,
                    owner, member, descriptor, itf));
            }

            @Override
            public void visitFieldInsn(int opcode, String owner, String member, String descriptor) {
                boolean stat = opcode == Opcodes.GETSTATIC || opcode == Opcodes.PUTSTATIC;
                check(new Handle(stat ? Opcodes.H_GETSTATIC : Opcodes.H_GETFIELD, owner, member, descriptor, false));
            }

            @Override
            public void visitLdcInsn(Object constant) {
                if (constant instanceof Handle) check((Handle) constant);
            }

            @Override
            public void visitInvokeDynamicInsn(String name, String desc, Handle bootstrap, Object... args) {
                check(bootstrap);
                for (Object arg : args) visitLdcInsn(arg);
            }
        };
    }
}
