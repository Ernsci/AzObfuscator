package studio.azstudio.azobfuscator.mapping;

import studio.azstudio.azobfuscator.analysis.AnalysisResult;
import studio.azstudio.azobfuscator.analysis.ClassAnalysis;
import studio.azstudio.azobfuscator.analysis.HierarchyAnalyzer;
import studio.azstudio.azobfuscator.analysis.SafetyClassification;
import studio.azstudio.azobfuscator.analysis.SymbolRecord;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MappingGenerator {

    public MappingRegistry generate(AnalysisResult analysis, RenamingOptions options) {
        return generate(analysis, options, null);
    }

    public MappingRegistry generate(AnalysisResult analysis, RenamingOptions options, MappingRegistry existing) {
        MappingRegistry registry = new MappingRegistry();
        if (existing != null) {
            existing.classes().forEach(registry::mapClass);
            existing.methods().forEach(registry::mapMethod);
            existing.fields().forEach(registry::mapField);
            existing.packages().forEach(registry::mapPackage);
        }
        if (analysis == null) return registry;

        boolean renameClasses = options.enabled() && options.classes();
        boolean renamePackages = options.enabled() && options.packages();
        boolean renameMethods = options.enabled() && options.methods();
        boolean renameFields = options.enabled() && options.fields();

        List<ClassAnalysis> classes = new ArrayList<>(analysis.classes().values());
        classes.sort(Comparator.comparing(ClassAnalysis::internalName));

        NameFactory classNames = new NameFactory("c");
        NameFactory packageNames = new NameFactory("p");

        if (renameClasses) {
            for (ClassAnalysis ca : classes) {
                if (ca.classSymbol().classification() == SafetyClassification.PRESERVE) continue;
                if (hasStrongReflectionNaming(ca)) continue;
                String original = ca.internalName();
                if (registry.classes().containsKey(original)) continue;
                String pkg = packageOf(original);
                String simple = simpleName(original);
                String newPkg = pkg;
                if (renamePackages && !pkg.isEmpty()) {
                    newPkg = registry.packages().get(pkg);
                    if (newPkg == null) {
                        newPkg = "az/obf/" + packageNames.next();
                        while (registry.packages().containsValue(newPkg)) newPkg = "az/obf/" + packageNames.next();
                        registry.mapPackage(pkg, newPkg);
                    }
                } else if (renamePackages && pkg.isEmpty()) {
                    newPkg = "";
                }
                String newSimple = classNames.next();
                String renamed = newPkg.isEmpty() ? newSimple : newPkg + "/" + newSimple;
                while (registry.classes().containsValue(renamed) || renamed.equals(original)) {
                    renamed = (newPkg.isEmpty() ? "" : newPkg + "/") + classNames.next();
                }
                registry.mapClass(original, renamed);
            }
        } else if (renamePackages) {
            // package-only renaming not supported in this minimal Phase 3 pass; keep conservative.
        }

        if (renameMethods) {
            generateMethodMappings(analysis, classes, registry);
        }
        if (renameFields) {
            generateFieldMappings(analysis, classes, registry);
        }

        return registry;
    }

    private static boolean hasStrongReflectionNaming(ClassAnalysis ca) {
        for (String p : ca.reflectionPatterns()) {
            if (p == null) continue;
            if (p.startsWith("Class.forName") || p.startsWith("ClassLoader.loadClass") || p.startsWith("MethodHandles.Lookup")) return true;
            if (p.startsWith("String class literal: ") && p.contains(ca.internalName().replace('/', '.'))) return true;
        }
        return false;
    }

    private void generateMethodMappings(AnalysisResult analysis, List<ClassAnalysis> classes, MappingRegistry registry) {
        Map<String, Set<String>> groups = new LinkedHashMap<>();
        Map<String, String> ownerToGroup = new HashMap<>();

        for (ClassAnalysis ca : classes) {
            if (ca.classSymbol().classification() == SafetyClassification.PRESERVE) continue;
            for (MethodNode method : ca.classNode().methods) {
                if ("<init>".equals(method.name) || "<clinit>".equals(method.name)) continue;
                if (isKnownJdkObjectMethod(method.name, method.desc)) continue;
                SymbolRecord rec = ca.methods().get(method.name + method.desc);
                if (rec == null || rec.classification() != SafetyClassification.SAFE) continue;
                String key = MappingRegistry.methodKey(ca.internalName(), method.name, method.desc);
                if (ownerToGroup.containsKey(key)) continue;
                Set<String> group;
                if ((method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0) {
                    group = Set.of(key);
                } else {
                    group = collectMethodGroup(analysis, ca.internalName(), method.name, method.desc);
                }
                String groupId = "mgrp:" + ca.internalName() + "." + method.name + method.desc;
                for (String member : group) {
                    ownerToGroup.put(member, groupId);
                }
                groups.put(groupId, group);
            }
        }

        NameFactory methodNames = new NameFactory("m");
        Set<String> usedGroupIds = new HashSet<>();
        for (ClassAnalysis ca : classes) {
            for (MethodNode method : ca.classNode().methods) {
                String key = MappingRegistry.methodKey(ca.internalName(), method.name, method.desc);
                String groupId = ownerToGroup.get(key);
                if (groupId == null || !usedGroupIds.add(groupId)) continue;
                Set<String> group = groups.get(groupId);
                if (group == null) continue;
                if (!canRenameMethodGroup(analysis, group)) continue;
                String existingName = registry.methods().get(key);
                String newName = existingName != null ? existingName : methodNames.next();
                for (String member : group) {
                    if (!registry.methods().containsKey(member)) registry.mapMethod(member, newName);
                }
            }
        }
    }

    private Set<String> collectMethodGroup(AnalysisResult analysis, String owner, String name, String desc) {
        Set<String> group = new HashSet<>();
        collectUpAndDown(analysis, owner, name, desc, group, new HashSet<>());
        return group;
    }

    private void collectUpAndDown(AnalysisResult analysis, String owner, String name, String desc, Set<String> group, Set<String> visitedTypes) {
        collectUp(analysis, owner, name, desc, group, new HashSet<>());
        // descendants of every member owner (plugin classes)
        Set<String> owners = new HashSet<>();
        for (String member : group) {
            String[] parts = splitMethodKey(member);
            owners.add(parts[0]);
        }
        Set<String> seen = new HashSet<>(owners);
        java.util.ArrayDeque<String> q = new java.util.ArrayDeque<>(owners);
        while (!q.isEmpty()) {
            String cur = q.poll();
            if ("java/lang/Object".equals(cur)) continue;
            Set<String> directChildren = analysis.classToChildren().get(cur);
            if (directChildren == null) continue;
            for (String child : directChildren) {
                if (!seen.add(child)) continue;
                ClassAnalysis childAnalysis = analysis.getClass(child);
                if (childAnalysis == null) continue;
                group.add(MappingRegistry.methodKey(child, name, desc));
                q.add(child);
            }
        }
    }

    private void collectUp(AnalysisResult analysis, String owner, String name, String desc, Set<String> group, Set<String> visitedTypes) {
        if (!visitedTypes.add(owner)) return;
        String key = MappingRegistry.methodKey(owner, name, desc);
        boolean external = !analysis.isPluginClass(owner);
        boolean includeOwner = !external || (isJdkOwner(owner) && isKnownJdkObjectMethod(name, desc)) || (!isJdkOwner(owner));
        if (external && isJdkOwner(owner) && !isKnownJdkObjectMethod(name, desc)) {
            includeOwner = false;
        }
        if (includeOwner) {
            group.add(key);
        }

        ClassAnalysis ca = analysis.getClass(owner);
        if (ca != null) {
            org.objectweb.asm.tree.ClassNode node = ca.classNode();
            if (node.superName != null) {
                collectUp(analysis, node.superName, name, desc, group, visitedTypes);
            }
            if (node.interfaces != null) {
                for (String itf : node.interfaces) {
                    collectUp(analysis, itf, name, desc, group, visitedTypes);
                }
            }
        } else if (external && !isJdkOwner(owner)) {
            group.add(key);
        }
    }

    private boolean canRenameMethodGroup(AnalysisResult analysis, Set<String> group) {
        for (String member : group) {
            String[] parts = splitMethodKey(member);
            String owner = parts[0];
            String name = parts[1];
            String desc = parts[2];
            if (isSpecialName(name)) return false;
            ClassAnalysis ca = analysis.getClass(owner);
            if (ca == null) {
                // external owner in hierarchy: conservative by default.
                if (isJdkOwner(owner)) {
                    if (isKnownJdkObjectMethod(name, desc)) return false;
                    // JDK methods we don't recognize are still risky to rename as overrides.
                    return false;
                }
                return false;
            }
            SymbolRecord rec = ca.methods().get(name + desc);
            if (rec == null) {
                // inherited method not declared here; safe if owner is plugin class.
                continue;
            }
            if (rec.classification() == SafetyClassification.PRESERVE) return false;
            if ((rec.access() & (org.objectweb.asm.Opcodes.ACC_NATIVE)) != 0) return false;
        }
        return !group.isEmpty();
    }

    private static boolean isJdkOwner(String owner) {
        return owner.startsWith("java/") || owner.startsWith("javax/") || owner.startsWith("jdk/") || owner.startsWith("sun/") || owner.startsWith("com/sun/");
    }

    private static boolean isKnownJdkObjectMethod(String name, String desc) {
        return ("equals".equals(name) && "(Ljava/lang/Object;)Z".equals(desc))
                || ("hashCode".equals(name) && "()I".equals(desc))
                || ("toString".equals(name) && "()Ljava/lang/String;".equals(desc))
                || ("clone".equals(name) && "()Ljava/lang/Object;".equals(desc))
                || ("finalize".equals(name) && "()V".equals(desc))
                || ("getClass".equals(name) && "()Ljava/lang/Class;".equals(desc))
                || ("wait".equals(name))
                || ("notify".equals(name))
                || ("notifyAll".equals(name));
    }

    private void generateFieldMappings(AnalysisResult analysis, List<ClassAnalysis> classes, MappingRegistry registry) {
        NameFactory fieldNames = new NameFactory("f");
        // avoid collisions with preloaded mappings
        java.util.Set<String> usedFieldNames = new java.util.HashSet<>(registry.fields().values());
        for (ClassAnalysis ca : classes) {
            for (FieldNode field : ca.classNode().fields) {
                SymbolRecord rec = ca.fields().get(field.name + field.desc);
                if (rec == null) continue;
                if (rec.classification() == SafetyClassification.PRESERVE) continue;
                if (hasRelatedField(analysis, ca.internalName(), field.name, field.desc)) continue;
                String key = MappingRegistry.fieldKey(ca.internalName(), field.name, field.desc);
                if (registry.fields().containsKey(key)) continue;
                String name = fieldNames.next();
                while (usedFieldNames.contains(name)) name = fieldNames.next();
                usedFieldNames.add(name);
                registry.mapField(key, name);
            }
        }
    }

    private boolean hasRelatedField(AnalysisResult analysis, String owner, String name, String desc) {
        // check supers
        ClassAnalysis ca = analysis.getClass(owner);
        if (ca != null) {
            org.objectweb.asm.tree.ClassNode node = ca.classNode();
            if (node.superName != null && declaresField(analysis, node.superName, name, desc)) return true;
            if (node.interfaces != null) {
                for (String itf : node.interfaces) if (declaresField(analysis, itf, name, desc)) return true;
            }
        }
        for (String child : HierarchyAnalyzer.descendants(analysis, owner)) {
            if (declaresField(analysis, child, name, desc)) return true;
        }
        // also if super is external non-JDK, be conservative
        if (ca != null && ca.classNode().superName != null && !analysis.isPluginClass(ca.classNode().superName)) {
            String superName = ca.classNode().superName;
            if (!(superName.startsWith("java/") || superName.startsWith("javax/") || superName.startsWith("jdk/"))) {
                return true;
            }
        }
        return false;
    }

    private boolean declaresField(AnalysisResult analysis, String owner, String name, String desc) {
        ClassAnalysis ca = analysis.getClass(owner);
        if (ca == null) return false;
        return ca.fields().containsKey(name + desc);
    }

    private static String[] splitMethodKey(String key) {
        int dot = key.indexOf('.');
        String owner = key.substring(0, dot);
        String rest = key.substring(dot + 1);
        int paren = rest.indexOf('(');
        String name = rest.substring(0, paren);
        String desc = rest.substring(paren);
        return new String[]{owner, name, desc};
    }

    private static boolean isSpecialName(String name) {
        return "<init>".equals(name) || "<clinit>".equals(name);
    }

    private static String packageOf(String internalName) {
        int idx = internalName.lastIndexOf('/');
        return idx < 0 ? "" : internalName.substring(0, idx);
    }

    private static String simpleName(String internalName) {
        int idx = internalName.lastIndexOf('/');
        return idx < 0 ? internalName : internalName.substring(idx + 1);
    }

    private static final class NameFactory {
        private final String prefix;
        private int n = 0;
        NameFactory(String prefix) { this.prefix = prefix; }
        String next() {
            // simple deterministic alphabetic-ish name
            String s = toName(n++);
            return prefix + s;
        }
        private static String toName(int n) {
            String chars = "abcdefghijklmnopqrstuvwxyz";
            StringBuilder sb = new StringBuilder();
            int v = n;
            do {
                sb.append(chars.charAt(v % 26));
                v = v / 26 - 1;
            } while (v >= 0);
            return sb.reverse().toString();
        }
    }
}
