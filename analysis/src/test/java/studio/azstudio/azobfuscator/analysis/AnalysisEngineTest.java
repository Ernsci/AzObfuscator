package studio.azstudio.azobfuscator.analysis;

import org.junit.jupiter.api.Test;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarReader;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AnalysisEngineTest {

    @Test
    void detectsBukkitPlatformAndMainClass() throws Exception {
        AnalysisResult result = new AnalysisEngine().analyze(fixture("simplePluginJar"));

        assertEquals("bukkit", result.detectedPlatform());
        assertEquals("com/example/simpleplugin/SimplePlugin", result.pluginMainClass());
        ClassAnalysis main = result.getClass("com/example/simpleplugin/SimplePlugin");
        assertNotNull(main);
        assertEquals(SafetyClassification.PRESERVE, main.classSymbol().classification());
    }

    @Test
    void marksReflectionAsConservative() throws Exception {
        AnalysisResult result = new AnalysisEngine().analyze(fixture("reflectionPluginJar"));

        ClassAnalysis main = result.getClass("com/example/reflectionplugin/ReflectionPlugin");
        assertNotNull(main);
        assertFalse(main.reflectionPatterns().isEmpty(), "expected reflection patterns");

        SymbolRecord method = main.methods().get("callByReflection(Ljava/lang/String;)Ljava/lang/Object;");
        assertNotNull(method);
        assertNotEquals(SafetyClassification.SAFE, method.classification());

        boolean hasReflectionWarning = result.warnings().stream().anyMatch(w -> w.toLowerCase().contains("reflection"));
        assertTrue(hasReflectionWarning, "expected reflection warning");
    }

    @Test
    void preservesJvmSpecialMethods() throws Exception {
        AnalysisResult result = new AnalysisEngine().analyze(fixture("simplePluginJar"));
        ClassAnalysis main = result.getClass("com/example/simpleplugin/SimplePlugin");
        assertNotNull(main);

        SymbolRecord ctor = main.methods().get("<init>()V");
        assertNotNull(ctor);
        assertEquals(SafetyClassification.PRESERVE, ctor.classification());
    }

    private static JarArchive fixture(String property) throws Exception {
        String value = System.getProperty(property);
        assertNotNull(value, property + " system property is required");
        Path path = Path.of(value);
        assertTrue(Files.exists(path), "fixture missing: " + path);
        return JarReader.read(path);
    }
}
