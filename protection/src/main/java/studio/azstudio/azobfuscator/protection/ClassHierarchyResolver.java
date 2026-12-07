package studio.azstudio.azobfuscator.protection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

public final class ClassHierarchyResolver {

    private record TypeInfo(String superName, List<String> interfaces, boolean isInterface) {}

    private final Map<String, TypeInfo> known = new HashMap<>();

    public ClassHierarchyResolver(JarArchive archive, List<Path> classpathJars) {
        if (archive != null) {
            for (JarEntryData entry : archive.entries()) {
                if (entry.isClassFile()) {
                    indexBytes(entry.bytes());
                }
            }
        }
        if (classpathJars != null) {
            for (Path jarPath : classpathJars) {
                if (jarPath == null || !Files.isRegularFile(jarPath)) continue;
                indexJar(jarPath);
            }
        }
    }

    public static ClassHierarchyResolver forArchive(JarArchive archive) {
        return new ClassHierarchyResolver(archive, List.of());
    }

    private void indexJar(Path jarPath) {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            var entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory() || !entry.getName().endsWith(".class")) continue;
                try (InputStream in = jar.getInputStream(entry)) {
                    indexBytes(in.readAllBytes());
                } catch (RuntimeException | IOException ignored) {
                }
            }
        } catch (IOException ignored) {
        }
    }

    private void indexBytes(byte[] bytes) {
        try {
            ClassReader reader = new ClassReader(bytes);
            String name = reader.getClassName();
            if (name == null || known.containsKey(name)) return;
            boolean iface = (reader.getAccess() & Opcodes.ACC_INTERFACE) != 0;
            String sup = reader.getSuperName();
            String[] ifaces = reader.getInterfaces();
            known.put(name, new TypeInfo(sup, ifaces == null ? List.of() : List.of(ifaces), iface));
        } catch (RuntimeException ignored) {
        }
    }

    public String getCommonSuperClass(String type1, String type2) {
        if (type1 == null || type2 == null) return "java/lang/Object";
        if (type1.equals(type2)) return type1;
        if ("java/lang/Object".equals(type1) || "java/lang/Object".equals(type2)) return "java/lang/Object";

        if (isAssignableFrom(type1, type2)) return type1;
        if (isAssignableFrom(type2, type1)) return type2;

        TypeInfo info1 = resolve(type1);
        TypeInfo info2 = resolve(type2);
        if ((info1 != null && info1.isInterface()) || (info2 != null && info2.isInterface())) {
            return "java/lang/Object";
        }

        Set<String> ancestors1 = new HashSet<>();
        String cur = type1;
        while (cur != null && ancestors1.add(cur)) {
            TypeInfo info = resolve(cur);
            cur = info == null ? null : info.superName();
        }

        cur = type2;
        Set<String> visited2 = new HashSet<>();
        while (cur != null && visited2.add(cur)) {
            if (ancestors1.contains(cur)) return cur;
            TypeInfo info = resolve(cur);
            cur = info == null ? null : info.superName();
        }
        return "java/lang/Object";
    }

    private boolean isAssignableFrom(String target, String candidate) {
        if (target.equals(candidate)) return true;
        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(candidate);
        visited.add(candidate);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            TypeInfo info = resolve(cur);
            if (info == null) continue;
            if (info.superName() != null) {
                if (target.equals(info.superName())) return true;
                if (visited.add(info.superName())) queue.add(info.superName());
            }
            for (String iface : info.interfaces()) {
                if (target.equals(iface)) return true;
                if (visited.add(iface)) queue.add(iface);
            }
        }
        return false;
    }

    private TypeInfo resolve(String internalName) {
        if (internalName == null) return null;
        TypeInfo info = known.get(internalName);
        if (info != null) return info;
        try {
            Class<?> cls = Class.forName(internalName.replace('/', '.'), false, ClassHierarchyResolver.class.getClassLoader());
            String sup = cls.getSuperclass() == null ? null : cls.getSuperclass().getName().replace('.', '/');
            List<String> ifaces = new ArrayList<>();
            for (Class<?> i : cls.getInterfaces()) {
                ifaces.add(i.getName().replace('.', '/'));
            }
            info = new TypeInfo(sup, ifaces, cls.isInterface());
            known.put(internalName, info);
            return info;
        } catch (Throwable ignored) {
            return null;
        }
    }
}
