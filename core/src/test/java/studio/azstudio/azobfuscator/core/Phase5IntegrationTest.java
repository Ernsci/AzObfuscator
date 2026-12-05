package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class Phase5IntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void metadataCleanupRemovesSourceAndLocalVars() throws Exception {
        Path input = tempDir.resolve("in.jar");
        Path output = tempDir.resolve("out.jar");
        writeDebugJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;
        config.protection.strings.enabled = false;
        config.protection.constants.enabled = false;
        config.protection.metadata.removeSourceFile = true;
        config.protection.metadata.removeLocalVariables = true;
        config.protection.metadata.removeLineNumbers = true;

        new AzObfuscatorEngine().protect(input, output, config);
        byte[] bytes = readClassBytes(output, "sample/Debug.class");
        ClassReader reader = new ClassReader(bytes);
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        assertNull(node.sourceFile);
        for (MethodNode m : node.methods) {
            assertTrue(m.localVariables == null || m.localVariables.isEmpty(), "locals should be removed: " + m.name);
            boolean hasLine = false;
            for (AbstractInsnNode insn : m.instructions) {
                if (insn instanceof LineNumberNode) { hasLine = true; break; }
            }
            assertFalse(hasLine, "line numbers should be removed: " + m.name);
        }
    }

    @Test
    void integrityAndReportFilesAreWrittenWhenEnabled() throws Exception {
        Path input = tempDir.resolve("in2.jar");
        Path output = tempDir.resolve("out2.jar");
        writeDebugJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;
        config.protection.strings.enabled = false;
        config.protection.constants.enabled = false;
        config.reporting.enabled = true;
        config.reporting.reportFile = "az-report.json";
        config.protection.integrity.enabled = true;
        config.protection.integrity.manifest = true;

        new AzObfuscatorEngine().protect(input, output, config);
        assertTrue(Files.exists(output.resolveSibling("az-report.json")));
        assertTrue(Files.exists(output.resolveSibling("az-integrity.json")));
        String report = Files.readString(output.resolveSibling("az-report.json"));
        assertTrue(report.contains("\"tool\""));
        assertTrue(report.contains("AzObfuscator"));
    }

    @Test
    void controlFlowDisabledByDefaultProducesVerifiedOutput() throws Exception {
        Path input = tempDir.resolve("in3.jar");
        Path output = tempDir.resolve("out3.jar");
        writeDebugJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;
        config.protection.strings.enabled = false;
        config.protection.constants.enabled = false;
        config.protection.controlFlow.enabled = false;

        new AzObfuscatorEngine().protect(input, output, config);
        assertTrue(ArchiveVerifier.verify(output).success());
    }

    @Test
    void lightControlFlowProducesVerifiedRunnableClass() throws Exception {
        Path input = tempDir.resolve("in4.jar");
        Path output = tempDir.resolve("out4.jar");
        writeDebugJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;
        config.protection.strings.enabled = false;
        config.protection.constants.enabled = false;
        config.protection.controlFlow.enabled = true;
        config.protection.controlFlow.light = true;
        config.protection.metadata.removeSourceFile = false;
        config.protection.metadata.removeLocalVariables = false;
        config.protection.metadata.removeLineNumbers = false;

        new AzObfuscatorEngine().protect(input, output, config);
        assertTrue(ArchiveVerifier.verify(output).success());

        try (java.net.URLClassLoader cl = new java.net.URLClassLoader(new java.net.URL[]{output.toUri().toURL()}, null)) {
            Class<?> c = cl.loadClass("sample.Debug");
            Object inst = c.getDeclaredConstructor().newInstance();
            assertEquals("ok", c.getDeclaredMethod("hello").invoke(inst));
        }
    }

    private static byte[] readClassBytes(Path jar, String name) throws IOException {
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jar.toFile())) {
            JarEntry e = jf.getJarEntry(name);
            try (var in = jf.getInputStream(e)) { return in.readAllBytes(); }
        }
    }

    private static void writeDebugJar(Path jar) throws IOException {
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(jar))) {
            jos.putNextEntry(new JarEntry("sample/Debug.class"));
            jos.write(buildDebugClass());
            jos.closeEntry();
        }
    }

    private static byte[] buildDebugClass() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V21, ACC_PUBLIC, "sample/Debug", null, "java/lang/Object", null);
        cw.visitSource("Debug.java", null);

        MethodVisitor init = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        Label l0 = new Label();
        init.visitLabel(l0);
        init.visitLineNumber(1, l0);
        init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(RETURN);
        Label l1 = new Label();
        init.visitLabel(l1);
        init.visitLocalVariable("this", "Lsample/Debug;", null, l0, l1, 0);
        init.visitMaxs(1, 1);
        init.visitEnd();

        MethodVisitor hello = cw.visitMethod(ACC_PUBLIC, "hello", "()Ljava/lang/String;", null, null);
        hello.visitCode();
        Label h0 = new Label();
        hello.visitLabel(h0);
        hello.visitLineNumber(3, h0);
        hello.visitLdcInsn("ok");
        hello.visitInsn(ARETURN);
        Label h1 = new Label();
        hello.visitLabel(h1);
        hello.visitLocalVariable("this", "Lsample/Debug;", null, h0, h1, 0);
        hello.visitMaxs(1, 1);
        hello.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }
}
