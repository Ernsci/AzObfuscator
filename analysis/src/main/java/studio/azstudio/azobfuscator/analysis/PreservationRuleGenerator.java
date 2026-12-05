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
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec == null) continue;
                    if (isSpecial(method.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "JVM special method");
                    } else if ((method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0) {
                        rec.mark(SafetyClassification.PRESERVE, "Potential override of external API method");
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

    private static boolean isSpecial(String name) {
        return "<init>".equals(name) || "<clinit>".equals(name);
    }
}
