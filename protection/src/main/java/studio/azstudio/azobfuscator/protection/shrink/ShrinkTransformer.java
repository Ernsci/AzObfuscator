package studio.azstudio.azobfuscator.protection.shrink;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.TypeInsnNode;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ShrinkTransformer {

    public static final class Options {
        public final boolean enabled;
        public final boolean removeUnusedClasses;
        public final boolean stripMetadataFiles;
        public final List<String> keepNativePlatforms;
        public final Set<String> rootInternalNames;

        public Options(
                boolean enabled,
                boolean removeUnusedClasses,
                boolean stripMetadataFiles,
                List<String> keepNativePlatforms,
                Set<String> rootInternalNames
        ) {
            this.enabled = enabled;
            this.removeUnusedClasses = removeUnusedClasses;
            this.stripMetadataFiles = stripMetadataFiles;
            this.keepNativePlatforms = keepNativePlatforms == null ? List.of() : List.copyOf(keepNativePlatforms);
            this.rootInternalNames = rootInternalNames == null ? Set.of() : Set.copyOf(rootInternalNames);
        }
    }

    public JarArchive apply(JarArchive archive, Options options) {
        if (options == null || !options.enabled) {
            return archive;
        }

        Set<String> reachableClasses = options.removeUnusedClasses
                ? computeReachableClasses(archive, options.rootInternalNames)
                : null;

        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (entry.directory()) {
                continue;
            }
            String name = entry.name();
            if (options.stripMetadataFiles && isStrippableMetadataFile(name)) {
                continue;
            }
            if (!options.keepNativePlatforms.isEmpty() && isFilteredOutNative(name, options.keepNativePlatforms)) {
                continue;
            }
            if (reachableClasses != null && entry.isClassFile()) {
                String internalName = name.substring(0, name.length() - ".class".length());
                if (!reachableClasses.contains(internalName)) {
                    continue;
                }
            }
            out.add(entry);
        }
        return new JarArchive(out);
    }

    private static boolean isStrippableMetadataFile(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.equals("module-info.class") || lower.endsWith("/module-info.class")) {
            return true;
        }
        if (lower.startsWith("meta-inf/maven/")
                || lower.startsWith("meta-inf/proguard/")
                || lower.equals("meta-inf/index.list")
                || lower.startsWith("meta-inf/license")
                || lower.startsWith("meta-inf/notice")
                || lower.startsWith("meta-inf/dependencies")
                || lower.equals("meta-inf/al2.0")
                || lower.equals("meta-inf/lgpl2.1")) {
            return true;
        }
        if (!lower.contains("/")) {
            return lower.startsWith("readme")
                    || lower.startsWith("license")
                    || lower.startsWith("notice")
                    || lower.startsWith("changelog")
                    || lower.startsWith("contributing")
                    || lower.startsWith("authors");
        }
        return false;
    }

    private static boolean isFilteredOutNative(String name, List<String> keepPlatforms) {
        String lower = name.toLowerCase(Locale.ROOT);
        boolean isNative = lower.endsWith(".so")
                || lower.endsWith(".dll")
                || lower.endsWith(".dylib")
                || lower.endsWith(".jnilib");
        if (!isNative) {
            return false;
        }
        String normalizedPath = lower.replace('-', '/').replace('_', '/');
        for (String platform : keepPlatforms) {
            if (platform == null || platform.isBlank()) {
                continue;
            }
            String normalizedToken = platform.trim().toLowerCase(Locale.ROOT).replace('-', '/').replace('_', '/');
            if (lower.contains(platform.trim().toLowerCase(Locale.ROOT)) || normalizedPath.contains(normalizedToken)) {
                return false;
            }
        }
        return true;
    }

    private static Set<String> computeReachableClasses(JarArchive archive, Set<String> explicitRoots) {
        Map<String, ClassNode> allClasses = new HashMap<>();
        Set<String> roots = new HashSet<>(explicitRoots);

        for (JarEntryData entry : archive.entries()) {
            if (entry.isClassFile()) {
                String internalName = entry.name().substring(0, entry.name().length() - ".class".length());
                try {
                    ClassNode cn = new ClassNode();
                    new ClassReader(entry.bytes()).accept(cn, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    allClasses.put(internalName, cn);
                } catch (RuntimeException e) {
                    roots.add(internalName);
                }
            } else if (!entry.directory() && entry.name().startsWith("META-INF/services/")) {
                String content = new String(entry.bytes(), StandardCharsets.UTF_8);
                for (String rawLine : content.split("\\R")) {
                    String line = rawLine.trim();
                    int hash = line.indexOf('#');
                    if (hash >= 0) {
                        line = line.substring(0, hash).trim();
                    }
                    if (!line.isEmpty()) {
                        roots.add(line.replace('.', '/'));
                    }
                }
            }
        }

        for (Map.Entry<String, ClassNode> e : allClasses.entrySet()) {
            ClassNode cn = e.getValue();
            if (cn.superName != null && !cn.superName.equals("java/lang/Object") && !allClasses.containsKey(cn.superName)) {
                roots.add(e.getKey());
            }
            if (cn.interfaces != null) {
                for (String itf : cn.interfaces) {
                    if (!allClasses.containsKey(itf)) {
                        roots.add(e.getKey());
                        break;
                    }
                }
            }
        }

        Map<String, Set<String>> refs = new HashMap<>();
        for (Map.Entry<String, ClassNode> e : allClasses.entrySet()) {
            refs.put(e.getKey(), collectReferences(e.getValue(), allClasses.keySet()));
        }

        Set<String> visited = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        for (String root : roots) {
            if (allClasses.containsKey(root) && visited.add(root)) {
                queue.add(root);
            }
        }

        while (!queue.isEmpty()) {
            String current = queue.poll();
            for (String next : refs.getOrDefault(current, Collections.emptySet())) {
                if (allClasses.containsKey(next) && visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return visited;
    }

    private static Set<String> collectReferences(ClassNode cn, Set<String> knownClasses) {
        Set<String> out = new HashSet<>();
        addInternal(cn.superName, knownClasses, out);
        if (cn.interfaces != null) {
            for (String itf : cn.interfaces) {
                addInternal(itf, knownClasses, out);
            }
        }
        addInternal(cn.outerClass, knownClasses, out);
        addAnnotations(cn.visibleAnnotations, knownClasses, out);
        addAnnotations(cn.invisibleAnnotations, knownClasses, out);

        for (FieldNode f : cn.fields) {
            addDescriptor(f.desc, knownClasses, out);
            addAnnotations(f.visibleAnnotations, knownClasses, out);
            addAnnotations(f.invisibleAnnotations, knownClasses, out);
            if (f.value instanceof String s) {
                addStringRef(s, knownClasses, out);
            }
        }

        for (MethodNode m : cn.methods) {
            addDescriptor(m.desc, knownClasses, out);
            addAnnotations(m.visibleAnnotations, knownClasses, out);
            addAnnotations(m.invisibleAnnotations, knownClasses, out);
            if (m.exceptions != null) {
                for (String ex : m.exceptions) {
                    addInternal(ex, knownClasses, out);
                }
            }
            if (m.tryCatchBlocks != null) {
                for (TryCatchBlockNode tcb : m.tryCatchBlocks) {
                    addInternal(tcb.type, knownClasses, out);
                }
            }
            if (m.instructions != null) {
                for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode mi) {
                        addInternal(mi.owner, knownClasses, out);
                        addDescriptor(mi.desc, knownClasses, out);
                    } else if (insn instanceof FieldInsnNode fi) {
                        addInternal(fi.owner, knownClasses, out);
                        addDescriptor(fi.desc, knownClasses, out);
                    } else if (insn instanceof TypeInsnNode ti) {
                        addInternal(ti.desc, knownClasses, out);
                    } else if (insn instanceof MultiANewArrayInsnNode ma) {
                        addDescriptor(ma.desc, knownClasses, out);
                    } else if (insn instanceof LdcInsnNode ldc) {
                        if (ldc.cst instanceof Type t) {
                            addType(t, knownClasses, out);
                        } else if (ldc.cst instanceof Handle h) {
                            addInternal(h.getOwner(), knownClasses, out);
                            addDescriptor(h.getDesc(), knownClasses, out);
                        } else if (ldc.cst instanceof String s) {
                            addStringRef(s, knownClasses, out);
                        }
                    } else if (insn instanceof InvokeDynamicInsnNode indy) {
                        addDescriptor(indy.desc, knownClasses, out);
                        if (indy.bsm != null) {
                            addInternal(indy.bsm.getOwner(), knownClasses, out);
                            addDescriptor(indy.bsm.getDesc(), knownClasses, out);
                        }
                        if (indy.bsmArgs != null) {
                            for (Object arg : indy.bsmArgs) {
                                if (arg instanceof Handle h) {
                                    addInternal(h.getOwner(), knownClasses, out);
                                    addDescriptor(h.getDesc(), knownClasses, out);
                                } else if (arg instanceof Type t) {
                                    addType(t, knownClasses, out);
                                }
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    private static void addAnnotations(List<AnnotationNode> list, Set<String> known, Set<String> out) {
        if (list == null) {
            return;
        }
        for (AnnotationNode an : list) {
            addDescriptor(an.desc, known, out);
        }
    }

    private static void addStringRef(String s, Set<String> known, Set<String> out) {
        if (s == null || s.indexOf('.') <= 0 || s.indexOf(' ') >= 0) {
            return;
        }
        String internal = s.replace('.', '/');
        if (known.contains(internal)) {
            out.add(internal);
        }
    }

    private static void addDescriptor(String desc, Set<String> known, Set<String> out) {
        if (desc == null || desc.isEmpty()) {
            return;
        }
        try {
            Type t = Type.getType(desc);
            if (t.getSort() == Type.METHOD) {
                addType(t.getReturnType(), known, out);
                for (Type arg : t.getArgumentTypes()) {
                    addType(arg, known, out);
                }
            } else {
                addType(t, known, out);
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static void addType(Type t, Set<String> known, Set<String> out) {
        if (t == null) {
            return;
        }
        if (t.getSort() == Type.ARRAY) {
            addType(t.getElementType(), known, out);
        } else if (t.getSort() == Type.OBJECT) {
            addInternal(t.getInternalName(), known, out);
        }
    }

    private static void addInternal(String internal, Set<String> known, Set<String> out) {
        if (internal == null || internal.isEmpty()) {
            return;
        }
        String cleaned = internal;
        if (cleaned.startsWith("[")) {
            addDescriptor(cleaned, known, out);
            return;
        }
        if (known.contains(cleaned)) {
            out.add(cleaned);
        }
    }
}
