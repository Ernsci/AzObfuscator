package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class CallGraphAnalyzer {
    private CallGraphAnalyzer() {}

    public static Map<String, Set<String>> analyze(AnalysisResult result) {
        Map<String, Set<String>> calls = new LinkedHashMap<>();
        for (ClassAnalysis analysis : result.classes().values()) {
            for (MethodNode method : analysis.classNode().methods) {
                String from = analysis.internalName() + "." + method.name + method.desc;
                Set<String> to = calls.computeIfAbsent(from, k -> new LinkedHashSet<>());
                MethodScanner.scan(analysis, method);
                for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                    if (insn instanceof MethodInsnNode m) {
                        to.add(m.owner + "." + m.name + m.desc);
                    }
                }
            }
        }
        return Collections.unmodifiableMap(calls);
    }
}
