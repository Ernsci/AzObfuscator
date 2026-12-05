package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

public final class PreservationRuleGenerator {
    private PreservationRuleGenerator() {}

    public static void apply(AnalysisResult result) {
        apply(result, DependencyRules.defaults());
    }

    public static void apply(AnalysisResult result, DependencyRules rules) {
        for (ClassAnalysis analysis : result.classes().values()) {
            ClassNode node = analysis.classNode();

            if (rules != null && rules.isExcluded(node.name)) {
                analysis.classSymbol().mark(SafetyClassification.PRESERVE, "Excluded by dependency rules");
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec != null) rec.mark(SafetyClassification.PRESERVE, "Excluded by dependency rules");
                }
                for (var field : node.fields) {
                    SymbolRecord rec = analysis.fields().get(field.name + ":" + field.desc);
                    if (rec != null) rec.mark(SafetyClassification.PRESERVE, "Excluded by dependency rules");
                }
                continue;
            }
            if (rules != null && rules.keepClass(node.name)) {
                analysis.classSymbol().mark(SafetyClassification.PRESERVE, "Kept by user rule");
            }
            if (rules != null) {
                for (MethodNode method : node.methods) {
                    if (rules.keepMethod(node.name, method.name, method.desc)) {
                        SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                        if (rec != null) rec.mark(SafetyClassification.PRESERVE, "Kept by user rule");
                    }
                }
                // annotation keep
                for (MethodNode method : node.methods) {
                    if (hasKeptAnnotation(method, rules)) {
                        SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                        if (rec != null) rec.mark(SafetyClassification.PRESERVE, "Kept by annotation rule");
                    }
                }
                if (hasKeptAnnotation(node, rules)) {
                    analysis.classSymbol().mark(SafetyClassification.PRESERVE, "Kept by annotation rule");
                }
            }
            // include is an explicit ownership hint; no extra action needed for included classes.
            // defaultPolicy "preserve" keeps external API/reflection handling conservative (already enforced above).

            // Unknown / no metadata => conservative default
            if ("unknown".equals(result.detectedPlatform())) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Unknown platform: conservative default");
            }

            // External superclass/interface means overriding contracts may be external.
            boolean extendsExternal = node.superName != null && !result.isPluginClass(node.superName) && !DependencyAnalyzer.isJdk(node.superName);
            boolean implementsExternal = node.interfaces != null && node.interfaces.stream().anyMatch(i -> !result.isPluginClass(i) && !DependencyAnalyzer.isJdk(i));
            if (extendsExternal || implementsExternal) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Extends/implements external type");
                boolean bukkitListener = node.interfaces != null && node.interfaces.contains("org/bukkit/event/Listener");
                boolean bukkitCommand = node.interfaces != null && (node.interfaces.contains("org/bukkit/command/CommandExecutor") || node.interfaces.contains("org/bukkit/command/TabCompleter") || node.interfaces.contains("org/bukkit/command/TabExecutor"));
                boolean bukkitPlugin = "org/bukkit/plugin/java/JavaPlugin".equals(node.superName) || "org/bukkit/plugin/java/JavaPlugin".equals(node.name);
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec == null) continue;
                    if (isSpecial(method.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "JVM special method");
                    } else if (bukkitListener && (hasEventHandlerAnnotation(method) || looksLikeBukkitEventHandler(method))) {
                        rec.mark(SafetyClassification.PRESERVE, "Bukkit event handler method");
                    } else if (bukkitCommand && ("onCommand".equals(method.name) || "onTabComplete".equals(method.name))) {
                        rec.mark(SafetyClassification.PRESERVE, "Bukkit command callback");
                    } else if (bukkitPlugin && ("onEnable".equals(method.name) || "onDisable".equals(method.name) || "onLoad".equals(method.name) || "onCommand".equals(method.name) || "onTabComplete".equals(method.name))) {
                        rec.mark(SafetyClassification.PRESERVE, "Bukkit plugin lifecycle/callback method");
                    } else if ((method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0) {
                        boolean knownBukkitFramework = bukkitListener || bukkitCommand || bukkitPlugin;
                        if (!knownBukkitFramework) {
                            rec.mark(SafetyClassification.PRESERVE, "Potential override of external API method");
                        } else {
                            rec.mark(SafetyClassification.CAUTION, "Public method on Bukkit framework type (not a known callback)");
                        }
                    }
                }
            }

            // JVM special methods always preserved.
            for (MethodNode method : node.methods) {
                SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                if (rec == null) continue;
                if (isSpecial(method.name)) {
                    rec.mark(SafetyClassification.PRESERVE, "JVM special method");
                }
                if ((method.access & Opcodes.ACC_NATIVE) != 0) {
                    rec.mark(SafetyClassification.PRESERVE, "Native method");
                }
                if ((method.access & Opcodes.ACC_SYNTHETIC) != 0 && (method.access & Opcodes.ACC_BRIDGE) != 0) {
                    rec.mark(SafetyClassification.CAUTION, "Synthetic/bridge method");
                }
            }

            // Conservative default for public API classes.
            if ((node.access & Opcodes.ACC_PUBLIC) != 0 && "unknown".equals(result.detectedPlatform())) {
                // already marked caution above
            }

            // Records: preserve component accessors and canonical structure.
            if ("java/lang/Record".equals(node.superName) || node.recordComponents != null) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Record type");
                java.util.Set<String> componentNames = new java.util.HashSet<>();
                if (node.recordComponents != null) {
                    for (var c : node.recordComponents) componentNames.add(c.name);
                }
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec == null) continue;
                    if ("<init>".equals(method.name)) rec.mark(SafetyClassification.PRESERVE, "Record constructor");
                    if (componentNames.contains(method.name) && method.desc.startsWith("()")) {
                        rec.mark(SafetyClassification.PRESERVE, "Record component accessor");
                    }
                    if ("toString".equals(method.name) || "hashCode".equals(method.name) || "equals".equals(method.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "Record method");
                    }
                }
                for (var field : node.fields) {
                    SymbolRecord rec = analysis.fields().get(field.name + ":" + field.desc);
                    if (rec != null && componentNames.contains(field.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "Record component field");
                    }
                }
            }

            // Ensure class has at least a reason when preserved/caution.
            if (analysis.classSymbol().classification() == SafetyClassification.SAFE && hasPreservedMembers(analysis)) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Contains preserved/caution members");
            }
        }
    }

    private static boolean hasPreservedMembers(ClassAnalysis analysis) {
        for (SymbolRecord r : analysis.methods().values()) {
            if (r.classification() != SafetyClassification.SAFE) return true;
        }
        for (SymbolRecord r : analysis.fields().values()) {
            if (r.classification() != SafetyClassification.SAFE) return true;
        }
        return false;
    }

    private static boolean hasKeptAnnotation(MethodNode method, DependencyRules rules) {
        if (method.visibleAnnotations != null) for (var a : method.visibleAnnotations) if (rules.keepAnnotation(a.desc.replace('/', '.').replace("L","").replace(";",""))) return true;
        if (method.invisibleAnnotations != null) for (var a : method.invisibleAnnotations) if (rules.keepAnnotation(a.desc.replace('/', '.').replace("L","").replace(";",""))) return true;
        return false;
    }
    private static boolean hasKeptAnnotation(ClassNode node, DependencyRules rules) {
        if (node.visibleAnnotations != null) for (var a : node.visibleAnnotations) if (rules.keepAnnotation(a.desc.replace('/', '.').replace("L","").replace(";",""))) return true;
        if (node.invisibleAnnotations != null) for (var a : node.invisibleAnnotations) if (rules.keepAnnotation(a.desc.replace('/', '.').replace("L","").replace(";",""))) return true;
        return false;
    }

    private static boolean hasEventHandlerAnnotation(MethodNode method) {
        if (method.visibleAnnotations != null) {
            for (var ann : method.visibleAnnotations) {
                if ("Lorg/bukkit/event/EventHandler;".equals(ann.desc)) return true;
            }
        }
        if (method.invisibleAnnotations != null) {
            for (var ann : method.invisibleAnnotations) {
                if ("Lorg/bukkit/event/EventHandler;".equals(ann.desc)) return true;
            }
        }
        return false;
    }

    private static boolean looksLikeBukkitEventHandler(MethodNode method) {
        // Conservative fallback: public void method taking a single Bukkit Event parameter.
        if (!method.desc.startsWith("(L") || !method.desc.endsWith(")V")) return false;
        org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(method.desc);
        if (args.length != 1) return false;
        String arg = args[0].getInternalName();
        return arg.startsWith("org/bukkit/event/") || arg.endsWith("Event");
    }

    private static boolean isSpecial(String name) {
        return "<init>".equals(name) || "<clinit>".equals(name);
    }
}
