package studio.azstudio.azobfuscator.analysis;

import org.junit.jupiter.api.Test;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlatformDetectorTest {

    @Test
    void detectsBukkitFromPluginYml() {
        AnalysisResult result = analyzeWith("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\n");
        assertEquals("bukkit", result.detectedPlatform());
    }

    @Test
    void detectsSpigotFromSpigotApiReference() {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\n".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("com/e/T.class", classBytes("com/e/T", "org/spigotmc/Custom"), false, 0L)
        ));
        AnalysisResult result = new AnalysisEngine().analyze(archive);
        assertEquals("spigot", result.detectedPlatform());
    }

    @Test
    void detectsPaperFromPaperPluginYml() {
        AnalysisResult result = analyzeWith("paper-plugin.yml", "name: T\nmain: com.e.T\nversion: '1'\n");
        assertEquals("paper", result.detectedPlatform());
    }

    @Test
    void detectsFoliaWhenSupported() {
        AnalysisResult result = analyzeWith("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\nfolia-supported: true\n");
        assertEquals("folia", result.detectedPlatform());
    }

    @Test
    void detectsPurpurReference() {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\n".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("com/e/T.class", classBytes("com/e/T", "org/purpurmc/purpur/event/PlayerAFKEvent"), false, 0L)
        ));
        AnalysisResult result = new AnalysisEngine().analyze(archive);
        assertEquals("purpur", result.detectedPlatform());
    }

    @Test
    void detectsPufferfishReference() {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\n".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("com/e/T.class", classBytes("com/e/T", "gg/pufferfish/pufferfish/api/Some"), false, 0L)
        ));
        AnalysisResult result = new AnalysisEngine().analyze(archive);
        assertEquals("pufferfish", result.detectedPlatform());
    }

    @Test
    void detectsLeavesReference() {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("plugin.yml", "name: T\nmain: com.e.T\nversion: 1\n".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("com/e/T.class", classBytes("com/e/T", "top/leavesmc/leaves/api/Some"), false, 0L)
        ));
        AnalysisResult result = new AnalysisEngine().analyze(archive);
        assertEquals("leaves", result.detectedPlatform());
    }

    private static AnalysisResult analyzeWith(String name, String content) {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData(name, content.getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("com/e/T.class", classBytes("com/e/T", "org/bukkit/event/Listener"), false, 0L)
        ));
        return new AnalysisEngine().analyze(archive);
    }

    private static byte[] classBytes(String owner, String ref) {
        org.objectweb.asm.ClassWriter cw = new org.objectweb.asm.ClassWriter(0);
        cw.visit(org.objectweb.asm.Opcodes.V21, org.objectweb.asm.Opcodes.ACC_PUBLIC, owner, null, "java/lang/Object", new String[]{ref});
        var init = cw.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(org.objectweb.asm.Opcodes.ALOAD, 0);
        init.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(org.objectweb.asm.Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }
}
