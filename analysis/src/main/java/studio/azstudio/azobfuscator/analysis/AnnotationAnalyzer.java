package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.Set;

public final class AnnotationAnalyzer {
    private AnnotationAnalyzer() {}

    private static final Set<String> PRESERVE_ANNOTATIONS = Set.of(
            "org/bukkit/event/EventHandler",
            "org/bukkit/event/HandlerList",
            "com/google/inject/Inject",
            "javax/inject/Inject",
            "jakarta/inject/Inject"
    );

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            ClassNode node = analysis.classNode();
            inspect(analysis, analysis.classSymbol(), node.visibleAnnotations, "class");
            inspect(analysis, analysis.classSymbol(), node.invisibleAnnotations, "class");
            for (FieldNode field : node.fields) {
                SymbolRecord rec = analysis.fields().get(field.name + field.desc);
                if (rec != null) {
                    inspect(analysis, rec, field.visibleAnnotations, "field");
                    inspect(analysis, rec, field.invisibleAnnotations, "field");
                }
            }
            for (MethodNode method : node.methods) {
                SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                if (rec != null) {
                    inspect(analysis, rec, method.visibleAnnotations, "method");
                    inspect(analysis, rec, method.invisibleAnnotations, "method");
                }
            }
        }
    }

    private static void inspect(ClassAnalysis analysis, SymbolRecord symbol, List<AnnotationNode> annotations, String kind) {
        if (annotations == null) return;
        for (AnnotationNode ann : annotations) {
            String name = ann.desc == null ? "" : ann.desc;
            String internal = name.startsWith("L") && name.endsWith(";") ? name.substring(1, name.length() - 1) : name;
            if (PRESERVE_ANNOTATIONS.contains(internal)) {
                symbol.mark(SafetyClassification.PRESERVE, "Framework annotation @" + internal);
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Contains framework-annotated " + kind);
            } else if (!internal.isEmpty()) {
                symbol.mark(SafetyClassification.CAUTION, "Annotated " + kind + " @" + internal);
            }
        }
    }
}
