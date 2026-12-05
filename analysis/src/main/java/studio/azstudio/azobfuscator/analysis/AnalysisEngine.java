package studio.azstudio.azobfuscator.analysis;

import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarReader;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;

public final class AnalysisEngine {

    public AnalysisResult analyze(Path jarPath) throws IOException {
        return analyze(JarReader.read(jarPath));
    }

    public AnalysisResult analyze(JarArchive archive) {
        AnalysisResult result = ClassAnalyzer.analyze(archive);
        HierarchyAnalyzer.analyze(result);
        Map<String, Set<String>> callGraph = CallGraphAnalyzer.analyze(result);
        // Call graph is computed for Phase 2 analysis and future phases.
        if (callGraph.isEmpty()) {
            // no-op: empty graph is valid for empty/non-code archives
        }
        ReflectionAnalyzer.analyze(result);
        AnnotationAnalyzer.analyze(result);
        DependencyAnalyzer.analyze(result);
        PlatformDetector.detect(archive, result);
        FrameworkAnalyzer.analyze(archive, result);
        PreservationRuleGenerator.apply(result);
        return result;
    }
}
