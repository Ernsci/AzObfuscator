package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

public final class ReflectionAnalyzer {
    private ReflectionAnalyzer() {}

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            preserveReflectiveStringTargets(result, analysis);
            if (analysis.reflectionPatterns().isEmpty()) {
                continue;
            }
            analysis.classSymbol().mark(SafetyClassification.CAUTION, "Reflection patterns detected in class");
            boolean hasStrongReflection = false;
            for (String pattern : analysis.reflectionPatterns()) {
                String reason = "Reflection pattern: " + pattern;
                boolean strong = isStrongReflection(pattern);
                analysis.classSymbol().mark(strong ? SafetyClassification.CAUTION : SafetyClassification.SAFE, reason);
                if (strong) {
                    hasStrongReflection = true;
                    for (SymbolRecord method : analysis.methods().values()) {
                        method.mark(SafetyClassification.CAUTION, reason);
                    }
                    for (SymbolRecord field : analysis.fields().values()) {
                        field.mark(SafetyClassification.CAUTION, reason);
                    }
                }
            }
            if (hasStrongReflection || !analysis.reflectionPatterns().isEmpty()) {
                result.addWarning("Reflection-sensitive code detected in " + analysis.internalName() + " (" + analysis.reflectionPatterns().size() + " pattern(s))");
            }
        }
    }

    private static void preserveReflectiveStringTargets(AnalysisResult result, ClassAnalysis source) {
        for (FieldNode field : source.classNode().fields) {
            if (field.value instanceof String s) {
                preserveIfTargetClass(result, source, s);
            }
        }
        for (MethodNode method : source.classNode().methods) {
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof String s) {
                    preserveIfTargetClass(result, source, s);
                }
            }
        }
    }

    private static void preserveIfTargetClass(AnalysisResult result, ClassAnalysis source, String literal) {
        if (literal == null || literal.indexOf('.') <= 0 || literal.indexOf(' ') >= 0) {
            return;
        }
        String internal = literal.replace('.', '/');
        ClassAnalysis target = result.getClass(internal);
        if (target == null) {
            return;
        }
        String reason = "Reflectively referenced by class-name literal in " + source.internalName();
        target.classSymbol().mark(SafetyClassification.PRESERVE, reason);
        for (SymbolRecord method : target.methods().values()) {
            method.mark(SafetyClassification.PRESERVE, reason);
        }
        for (SymbolRecord field : target.fields().values()) {
            field.mark(SafetyClassification.PRESERVE, reason);
        }
    }

    private static boolean isStrongReflection(String pattern) {
        if (pattern == null) return false;
        return pattern.startsWith("Class.forName")
                || pattern.startsWith("Class.getDeclared")
                || pattern.startsWith("Class.getMethod")
                || pattern.startsWith("Class.getField")
                || pattern.startsWith("Class.getConstructor")
                || pattern.startsWith("Method.invoke")
                || pattern.startsWith("Constructor.newInstance")
                || pattern.startsWith("Field.get")
                || pattern.startsWith("Field.set")
                || pattern.startsWith("MethodHandles.Lookup")
                || pattern.startsWith("ClassLoader.loadClass")
                || pattern.startsWith("invokedynamic:")
                || pattern.contains("defineClass");
    }
}
