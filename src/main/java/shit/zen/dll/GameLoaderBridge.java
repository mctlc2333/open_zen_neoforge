package shit.zen.dll;

import asm.patchify.loader.PatchAgent;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * One-shot bootstrap that is loaded by a throwaway {@code URLClassLoader}
 * (parent = Forge GameClassLoader) and re-defines every class in zen.jar onto
 * the GameClassLoader itself.
 *
 * <p>This is necessary because retransformed Minecraft classes contain
 * {@code INVOKESTATIC} references to our patch handlers (e.g.
 * {@code INVOKESTATIC shit/zen/patch/ConnectionPatch.transformReceive}).
 * When the JVM resolves those references it uses the Minecraft class's
 * defining loader (cpw.mods.cl.ModuleClassLoader). If our classes only live
 * in a sibling URLClassLoader, resolution fails with
 * {@code NoClassDefFoundError} / {@code VerifyError}.</p>
 *
 * <p>Classes are defined in superclass/interface order. The attach API also
 * puts the agent jar on the system class path, so the system loader is able to
 * resolve zen classes too: defining a subclass before its superclass makes the
 * JVM resolve the superclass through
 * {@code gameLoader -> FML Plugins -> app}, which caches a copy in the system
 * loader where {@code net.minecraft.*} is not visible. Keeping the define
 * order dependency-sorted prevents that.</p>
 *
 * <p>Steps:</p>
 * <ol>
 *   <li>Use the live {@link Instrumentation} (already populated by
 *       {@code instrument.dll}'s {@code Agent_OnAttach}) to {@code redefineModule}
 *       java.base/java.lang open to this module, so reflective access to
 *       {@code ClassLoader.defineClass} works without JVM args.</li>
 *   <li>Walk the jar. {@code .class} entries get re-defined on the game
 *       loader; everything else is extracted to a temp directory and exposed
 *       via the {@code openzen.resources} system property so
 *       {@code Bootstrap} and {@code ZenClient} can still find their
 *       resources (mapping.srg, cloud assets, webui static files).</li>
 *   <li>Hand off to {@link DllBootstrap#start(String)} loaded through the
 *       game loader.</li>
 * </ol>
 */
public final class GameLoaderBridge {
    private static final Logger LOGGER = LogManager.getLogger(GameLoaderBridge.class);
    public static final String RESOURCES_PROP = "openzen.resources";

    private GameLoaderBridge() {
    }

    public static void load(String jarPath, ClassLoader gameLoader) throws Throwable {
        LOGGER.info("bridge.load jar={} gameLoader={}", jarPath, gameLoader);
        long t0 = System.nanoTime();

        Instrumentation inst = PatchAgent.getInstrumentation();
        if (inst == null) {
            throw new IllegalStateException("agent instrumentation returned null - "
                    + "did instrument.dll Agent_OnAttach run?");
        }

        openJavaBaseToSelf(inst);

        Method defineClass = ClassLoader.class.getDeclaredMethod(
                "defineClass", String.class, byte[].class, int.class, int.class);
        defineClass.setAccessible(true);

        Path resourceDir = Paths.get(System.getProperty("java.io.tmpdir"),
                "openzen-resources-" + ProcessHandle.current().pid());
        Files.createDirectories(resourceDir);

        // Read every entry first; classes are defined later in dependency order.
        LinkedHashMap<String, byte[]> pendingClasses = new LinkedHashMap<>();
        int resourceCount = 0;

        try (ZipFile zip = new ZipFile(jarPath)) {
            Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if (name.startsWith("META-INF/")) continue;

                byte[] bytes;
                try (InputStream is = zip.getInputStream(entry)) {
                    bytes = is.readAllBytes();
                }

                if (name.endsWith(".class")) {
                    String className = name.substring(0, name.length() - 6).replace('/', '.');
                    // GameLoaderBridge itself is already live in this URLClassLoader.
                    if (className.equals(GameLoaderBridge.class.getName())) continue;
                    pendingClasses.put(className, bytes);
                } else {
                    Path target = resourceDir.resolve(name);
                    Path parent = target.getParent();
                    if (parent != null) Files.createDirectories(parent);
                    Files.write(target, bytes);
                    resourceCount++;
                }
            }
        }

        List<String> order = defineOrder(pendingClasses);
        int defined = defineInOrder(defineClass, gameLoader, pendingClasses, order, inst);

        System.setProperty(RESOURCES_PROP, resourceDir.toAbsolutePath().toString());

        long ms = (System.nanoTime() - t0) / 1_000_000L;
        LOGGER.info("Defined {} / {} classes, extracted {} resources to {} ({} ms)",
                defined, order.size(), resourceCount, resourceDir, ms);

        int broken = verifyClasses(gameLoader, pendingClasses);
        if (broken > 0) {
            LOGGER.error("{} class(es) are NOT on the game loader; patch handlers that reference "
                    + "them will fail with NoClassDefFoundError", broken);
        }

        Class<?> bootstrapCls = Class.forName("shit.zen.dll.DllBootstrap", true, gameLoader);
        LOGGER.info("bootstrap loader (should be gameLoader): {}", bootstrapCls.getClassLoader());
        Method start = bootstrapCls.getMethod("start", String.class);
        start.invoke(null, jarPath);
    }

    /**
     * Builds a define order in which every superclass and interface of a class comes before
     * that class, so no define step ever falls through to a parent loader.
     */
    private static List<String> defineOrder(Map<String, byte[]> classes) {
        Map<String, List<String>> deps = new HashMap<>();
        for (Map.Entry<String, byte[]> entry : classes.entrySet()) {
            String[] refs = readTypeRefs(entry.getValue());
            List<String> parents = new ArrayList<>(2);
            if (refs != null) {
                for (int i = 1; i < refs.length; i++) {
                    String ref = refs[i];
                    if (ref != null && classes.containsKey(ref)) parents.add(ref);
                }
            }
            deps.put(entry.getKey(), parents);
        }
        List<String> order = new ArrayList<>(classes.size());
        Set<String> done = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        for (String name : classes.keySet()) {
            visit(name, deps, done, visiting, order);
        }
        return order;
    }

    private static void visit(String name, Map<String, List<String>> deps,
                              Set<String> done, Set<String> visiting, List<String> order) {
        if (done.contains(name) || visiting.contains(name)) return;
        visiting.add(name);
        List<String> parents = deps.get(name);
        if (parents != null) {
            for (String parent : parents) visit(parent, deps, done, visiting, order);
        }
        visiting.remove(name);
        done.add(name);
        order.add(name);
    }

    private static int defineInOrder(Method defineClass, ClassLoader gameLoader,
                                     Map<String, byte[]> classes, List<String> order,
                                     Instrumentation inst) {
        int defined = 0;
        for (String name : order) {
            byte[] bytes = classes.get(name);
            try {
                defineClass.invoke(gameLoader, name, bytes, 0, bytes.length);
                defined++;
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                Class<?> existing = findLoaded(inst, name);
                LOGGER.error("define {} failed: {}{}", name, cause,
                        existing == null ? "" : " (already loaded by " + existing.getClassLoader() + ")");
            }
        }
        return defined;
    }

    private static Class<?> findLoaded(Instrumentation inst, String name) {
        Class<?>[] loaded = inst.getAllLoadedClasses();
        if (loaded == null) return null;
        for (Class<?> c : loaded) {
            if (c != null && c.getName().equals(name)) return c;
        }
        return null;
    }

    /**
     * Confirms every jar class resolves on the game loader itself. A class resolving
     * anywhere else is a broken copy:that loader cannot see Minecraft classes.
     */
    private static int verifyClasses(ClassLoader gameLoader, Map<String, byte[]> classes) {
        int broken = 0;
        for (String name : classes.keySet()) {
            try {
                Class<?> c = Class.forName(name, false, gameLoader);
                if (c.getClassLoader() != gameLoader) {
                    broken++;
                    LOGGER.error("class {} resolved on foreign loader {}", name, c.getClassLoader());
                }
            } catch (Throwable t) {
                broken++;
                LOGGER.error("class {} is not loadable on gameLoader: {}", name, t.toString());
            }
        }
        if (broken == 0) {
            LOGGER.info("all {} classes verified on the game loader", classes.size());
        }
        return broken;
    }

    /**
     * Reads this class name, superclass name and interface names straight out of the class
     * file constant pool (no ASM needed - the agent copy runs before ASM is guaranteed to be
     * visible on its class loader).
     */
    private static String[] readTypeRefs(byte[] b) {
        try {
            int cpCount = u2(b, 8);
            String[] utf8 = new String[cpCount + 1];
            int[] classRef = new int[cpCount + 1];
            int p = 10;
            for (int i = 1; i < cpCount; i++) {
                int tag = b[p++] & 0xFF;
                switch (tag) {
                    case 1: {
                        int len = u2(b, p);
                        utf8[i] = new String(b, p + 2, len, StandardCharsets.UTF_8);
                        p += 2 + len;
                        break;
                    }
                    case 7:
                        classRef[i] = u2(b, p);
                        p += 2;
                        break;
                    case 8:
                    case 16:
                    case 19:
                    case 20:
                        p += 2;
                        break;
                    case 15:
                        p += 3;
                        break;
                    case 3:
                    case 4:
                    case 9:
                    case 10:
                    case 11:
                    case 12:
                    case 17:
                    case 18:
                        p += 4;
                        break;
                    case 5:
                    case 6:
                        p += 8;
                        i++;
                        break;
                    default:
                        return null;
                }
            }
            int thisIdx = u2(b, p + 2);
            int superIdx = u2(b, p + 4);
            int ifCount = u2(b, p + 6);
            String[] out = new String[2 + ifCount];
            out[0] = className(classRef, utf8, thisIdx);
            out[1] = superIdx == 0 ? null : className(classRef, utf8, superIdx);
            for (int k = 0; k < ifCount; k++) {
                out[2 + k] = className(classRef, utf8, u2(b, p + 8 + 2 * k));
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String className(int[] classRef, String[] utf8, int idx) {
        if (idx <= 0 || idx >= classRef.length) return null;
        int nameIdx = classRef[idx];
        if (nameIdx <= 0 || nameIdx >= utf8.length) return null;
        String name = utf8[nameIdx];
        return name == null ? null : name.replace('/', '.');
    }

    private static int u2(byte[] b, int off) {
        return ((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF);
    }

    private static void openJavaBaseToSelf(Instrumentation inst) {
        Module javaBase = ClassLoader.class.getModule();
        Module here = GameLoaderBridge.class.getModule();
        try {
            inst.redefineModule(
                    javaBase,
                    Set.of(),
                    Map.of(),
                    Map.of("java.lang", Set.of(here)),
                    Set.of(),
                    Map.of());
        } catch (Throwable t) {
            LOGGER.warn("redefineModule for java.base/java.lang failed (may be already open): {}",
                    t.toString());
        }
    }
}
