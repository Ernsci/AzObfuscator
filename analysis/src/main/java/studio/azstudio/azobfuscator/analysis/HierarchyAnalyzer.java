package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.ClassNode;

import java.util.LinkedHashSet;
import java.util.Set;

public final class HierarchyAnalyzer {
    private HierarchyAnalyzer() {}

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            ClassNode node = analysis.classNode();
            addEdge(result, node.superName, node.name);
            if (node.interfaces != null) {
                for (String itf : node.interfaces) {
                    addEdge(result, itf, node.name);
                }
            }
        }
    }

    private static void addEdge(AnalysisResult result, String parent, String child) {
        if (parent == null || parent.isBlank() || child == null || child.isBlank()) return;
        result.classToChildren().computeIfAbsent(parent, k -> new LinkedHashSet<>()).add(child);
    }

    public static Set<String> descendants(AnalysisResult result, String internalName) {
        Set<String> out = new LinkedHashSet<>();
        collectDescendants(result, internalName, out);
        return out;
    }

    private static void collectDescendants(AnalysisResult result, String internalName, Set<String> out) {
        Set<String> children = result.classToChildren().get(internalName);
        if (children == null) return;
        for (String child : children) {
            if (out.add(child)) {
                collectDescendants(result, child, out);
            }
        }
    }
}
