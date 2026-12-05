package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.*;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.objectweb.asm.Opcodes.*;

class ValueProtectionIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void protectsStringsAndConstantsPreservingSemantics() throws Exception {
        Path input = tempDir.resolve("in.jar");
        Path output = tempDir.resolve("out.jar");
        writeFixtureJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false; // isolate value protection

        ProcessingResult result = new AzObfuscatorEngine().protect(input, output, config);
        assertTrue(Files.exists(output));
        assertTrue(ArchiveVerifier.verify(output).success());
        assertTrue(result.message().contains("value protection"));

        // original string should not be a plain UTF8 constant in transformed class bytes (basic check)
        byte[] outBytes = readClassBytes(output, "sample/Values.class");
        String raw = new String(outBytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("Hello AzStudio!"), "plain string should be encoded");

        try (URLClassLoader cl = new URLClassLoader(new URL[]{output.toUri().toURL()}, null)) {
            Class<?> c = cl.loadClass("sample.Values");
            Object inst = c.getDeclaredConstructor().newInstance();
            assertEquals("Hello AzStudio!", invoke(c, inst, "text"));
            Method concat = c.getDeclaredMethod("concat", int.class);
            concat.setAccessible(true);
            assertEquals("prefix-42-suffix", concat.invoke(inst, 42));
            assertEquals(123456, invoke(c, inst, "number"));
            assertEquals(-99999, invoke(c, inst, "negative"));
            assertEquals(1234567890123L, invoke(c, inst, "big"));
            assertEquals(7, invoke(c, inst, "small")); // small ints intentionally not transformed
        }
    }

    @Test
    void canDisableStringAndConstantProtection() throws Exception {
        Path input = tempDir.resolve("in2.jar");
        Path output = tempDir.resolve("out2.jar");
        writeFixtureJar(input);

        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;
        config.protection.strings.enabled = false;
        config.protection.constants.enabled = false;

        new AzObfuscatorEngine().protect(input, output, config);
        byte[] outBytes = readClassBytes(output, "sample/Values.class");
        String raw = new String(outBytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertTrue(raw.contains("Hello AzStudio!"));
    }

    private static Object invoke(Class<?> c, Object inst, String name, Class<?>... types) throws Exception {
        Method m = c.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m.invoke(inst);
    }

    private static void writeFixtureJar(Path jar) throws IOException {
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(jar))) {
            jos.putNextEntry(new JarEntry("sample/Values.class"));
            jos.write(buildValuesClass());
            jos.closeEntry();
        }
    }

    private static byte[] readClassBytes(Path jar, String name) throws IOException {
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jar.toFile())) {
            JarEntry e = jf.getJarEntry(name);
            try (var in = jf.getInputStream(e)) {
                return in.readAllBytes();
            }
        }
    }

    private static byte[] buildValuesClass() {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(V21, ACC_PUBLIC, "sample/Values", null, "java/lang/Object", null);

        MethodVisitor init = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        MethodVisitor text = cw.visitMethod(ACC_PUBLIC, "text", "()Ljava/lang/String;", null, null);
        text.visitCode();
        text.visitLdcInsn("Hello AzStudio!");
        text.visitInsn(ARETURN);
        text.visitMaxs(1, 1);
        text.visitEnd();

        MethodVisitor concat = cw.visitMethod(ACC_PUBLIC, "concat", "(I)Ljava/lang/String;", null, null);
        concat.visitCode();
        concat.visitTypeInsn(NEW, "java/lang/StringBuilder");
        concat.visitInsn(DUP);
        concat.visitMethodInsn(INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false);
        concat.visitLdcInsn("prefix-");
        concat.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
        concat.visitVarInsn(ILOAD, 1);
        concat.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(I)Ljava/lang/StringBuilder;", false);
        concat.visitLdcInsn("-suffix");
        concat.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false);
        concat.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false);
        concat.visitInsn(ARETURN);
        concat.visitMaxs(2, 2);
        concat.visitEnd();

        MethodVisitor number = cw.visitMethod(ACC_PUBLIC, "number", "()I", null, null);
        number.visitCode();
        number.visitLdcInsn(123456);
        number.visitInsn(IRETURN);
        number.visitMaxs(1, 1);
        number.visitEnd();

        MethodVisitor negative = cw.visitMethod(ACC_PUBLIC, "negative", "()I", null, null);
        negative.visitCode();
        negative.visitLdcInsn(-99999);
        negative.visitInsn(IRETURN);
        negative.visitMaxs(1, 1);
        negative.visitEnd();

        MethodVisitor big = cw.visitMethod(ACC_PUBLIC, "big", "()J", null, null);
        big.visitCode();
        big.visitLdcInsn(1234567890123L);
        big.visitInsn(LRETURN);
        big.visitMaxs(2, 1);
        big.visitEnd();

        MethodVisitor small = cw.visitMethod(ACC_PUBLIC, "small", "()I", null, null);
        small.visitCode();
        small.visitIntInsn(BIPUSH, 7);
        small.visitInsn(IRETURN);
        small.visitMaxs(1, 1);
        small.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }
}
