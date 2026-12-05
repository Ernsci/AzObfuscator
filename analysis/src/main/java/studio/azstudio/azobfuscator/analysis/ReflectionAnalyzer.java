package studio.azstudio.azobfuscator.analysis;

public final class ReflectionAnalyzer {
    private ReflectionAnalyzer() {}

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            if (analysis.reflectionPatterns().isEmpty()) {
                continue;
            }
            // Conservative: real reflection patterns make the class caution.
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
            // Keep a warning for visibility, but don't poison members for weak heuristics.
            if (hasStrongReflection || !analysis.reflectionPatterns().isEmpty()) {
                result.addWarning("Reflection-sensitive code detected in " + analysis.internalName() + " (" + analysis.reflectionPatterns().size() + " pattern(s))");
            }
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
