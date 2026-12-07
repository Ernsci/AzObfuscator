package studio.azstudio.azobfuscator.analysis;

import java.util.List;

public record DependencyRules(String defaultPolicy, List<String> include, List<String> exclude,
                               List<String> keepClasses, List<String> keepMethods, List<String> keepAnnotations) {

    public static DependencyRules defaults() {
        return new DependencyRules("preserve", List.of(), List.of(), List.of(), List.of(), List.of());
    }

    public boolean keepClass(String internalName) { return matchesAny(internalName.replace('/', '.'), keepClasses); }
    public boolean keepMethod(String owner, String name, String desc) {
        String dotted = owner.replace('/', '.');
        String full = dotted + "." + name;
        String fullDesc = full + desc;
        if (matchesAny(full, keepMethods) || matchesAny(fullDesc, keepMethods) || matchesAny(name, keepMethods)) return true;
        return false;
    }
    public boolean keepAnnotation(String annotationInternalName) {
        if (annotationInternalName == null) return false;
        return matchesAny(annotationInternalName.replace('/', '.'), keepAnnotations);
    }

    public boolean isExcluded(String internalName) {
        String dotted = internalName.replace('/', '.');
        return matchesAny(dotted, exclude);
    }

    public boolean isIncluded(String internalName) {
        String dotted = internalName.replace('/', '.');
        return matchesAny(dotted, include);
    }

    public boolean shouldPreserveByOwnership(String internalName) {
        if (isIncluded(internalName)) return false;
        if (isExcluded(internalName)) return true;
        return "preserve".equalsIgnoreCase(defaultPolicy);
    }

    private static boolean matchesAny(String dotted, List<String> patterns) {
        if (patterns == null) return false;
        for (String p : patterns) {
            if (p == null || p.isBlank()) continue;
            if (matchesGlob(dotted, p.trim().replace('/', '.'))) return true;
        }
        return false;
    }

    private static boolean matchesGlob(String text, String pattern) {
        StringBuilder regex = new StringBuilder("^");
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (c == '*') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i += 2;
                } else {
                    regex.append("[^.]*");
                    i++;
                }
            } else if (".^$+()[]{}|\\?".indexOf(c) >= 0) {
                regex.append('\\').append(c);
                i++;
            } else {
                regex.append(c);
                i++;
            }
        }
        regex.append('$');
        return text.matches(regex.toString());
    }
}
