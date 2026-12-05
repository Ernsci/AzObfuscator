package studio.azstudio.azobfuscator.analysis;

public final class ReflectionAnalyzer {
    private ReflectionAnalyzer() {}

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            if (analysis.reflectionPatterns().isEmpty()) {
                continue;
            }
            // Conservative: reflection in a class makes the class and its members caution/preserve.
            analysis.classSymbol().mark(SafetyClassification.CAUTION, "Reflection patterns detected in class");
            for (String pattern : analysis.reflectionPatterns()) {
                String reason = "Reflection pattern: " + pattern;
                analysis.classSymbol().mark(classificationForPattern(pattern), reason);
                for (SymbolRecord method : analysis.methods().values()) {
                    method.mark(SafetyClassification.CAUTION, reason);
                }
                for (SymbolRecord field : analysis.fields().values()) {
                    field.mark(SafetyClassification.CAUTION, reason);
                }
            }
            result.addWarning("Reflection-sensitive code detected in " + analysis.internalName() + " (" + analysis.reflectionPatterns().size() + " pattern(s))");
        }
    }

    private static SafetyClassification classificationForPattern(String pattern) {
        if (pattern == null) return SafetyClassification.CAUTION;
        if (pattern.startsWith("Class.forName") || pattern.startsWith("Class.getDeclared")
                || pattern.startsWith("Class.getMethod") || pattern.startsWith("Class.getField")
                || pattern.startsWith("Method.invoke") || pattern.startsWith("Constructor.newInstance")
                || pattern.startsWith("MethodHandles.Lookup")
                || pattern.startsWith("invokedynamic")
                || pattern.startsWith("String class literal:")) {
            return SafetyClassification.PRESERVE;
        }
        return SafetyClassification.CAUTION;
    }
}
