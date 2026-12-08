package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import studio.azstudio.azobfuscator.analysis.AnalysisEngine;
import studio.azstudio.azobfuscator.analysis.AnalysisResult;
import studio.azstudio.azobfuscator.analysis.SafetyClassification;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.archive.JarWriter;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.protection.ClassHierarchyResolver;
import studio.azstudio.azobfuscator.protection.controlflow.ControlFlowTransformer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProductionReadinessTest {

    @Test
    void nonLightControlFlowNeverThrowsAndReturnsExactResult() throws Exception {
        byte[] clsBytes = buildCalcClass("com/example/CfTarget");
        JarArchive in = new JarArchive(List.of(new JarEntryData("com/example/CfTarget.class", clsBytes, false, 0L)));
        JarArchive out = new ControlFlowTransformer().apply(in, new ControlFlowTransformer.Options(true, false));
        byte[] transformed = out.get("com/example/CfTarget.class").orElseThrow().bytes();

        Class<?> loaded = new ByteArrayClassLoader().define("com.example.CfTarget", transformed);
        int result = (int) loaded.getMethod("add", int.class, int.class).invoke(null, 19, 23);
        assertEquals(42, result);
    }

    @Test
    void hierarchyResolverFindsCommonSuperclassAcrossArchiveAndClasspath(@TempDir Path tmp) throws Exception {
        byte[] base = buildSimpleClass("com/ext/BaseType", "java/lang/Object");
        byte[] subA = buildSimpleClass("com/plugin/SubA", "com/ext/BaseType");
        byte[] subB = buildSimpleClass("com/plugin/SubB", "com/ext/BaseType");

        Path cpJar = tmp.resolve("paper-api-mock.jar");
        JarWriter.write(new JarArchive(List.of(new JarEntryData("com/ext/BaseType.class", base, false, 0L))), cpJar);

        JarArchive pluginArchive = new JarArchive(List.of(
                new JarEntryData("com/plugin/SubA.class", subA, false, 0L),
                new JarEntryData("com/plugin/SubB.class", subB, false, 0L)
        ));

        ClassHierarchyResolver resolver = new ClassHierarchyResolver(pluginArchive, List.of(cpJar));
        assertEquals("com/ext/BaseType", resolver.getCommonSuperClass("com/plugin/SubA", "com/plugin/SubB"));
    }

    @Test
    void relocatedLibsExcludedByDefaultAndPluginInternalsRenamed(@TempDir Path tmp) throws Exception {
        byte[] mainCls = buildSimpleClass("me/eren/demo/DemoPlugin", "org/bukkit/plugin/java/JavaPlugin");
        byte[] internalCls = buildSimpleClass("me/eren/demo/InternalHelper", "java/lang/Object");
        byte[] shadedCls = buildSimpleClass("me/eren/demo/libs/hikari/HikariConfig", "java/lang/Object");
        byte[] pluginYml = "name: Demo\nversion: 1.0.0\nmain: me.eren.demo.DemoPlugin\n".getBytes(StandardCharsets.UTF_8);

        Path inJar = tmp.resolve("demo.jar");
        Path outJar = tmp.resolve("demo-protected.jar");
        JarWriter.write(new JarArchive(List.of(
                new JarEntryData("plugin.yml", pluginYml, false, 0L),
                new JarEntryData("me/eren/demo/DemoPlugin.class", mainCls, false, 0L),
                new JarEntryData("me/eren/demo/InternalHelper.class", internalCls, false, 0L),
                new JarEntryData("me/eren/demo/libs/hikari/HikariConfig.class", shadedCls, false, 0L)
        )), inJar);

        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.reporting.enabled = false;
        new AzObfuscatorEngine().protect(inJar, outJar, cfg);

        JarArchive protectedArchive = JarReader.read(outJar);
        assertTrue(protectedArchive.contains("me/eren/demo/DemoPlugin.class"));
        assertTrue(protectedArchive.contains("me/eren/demo/libs/hikari/HikariConfig.class"));
        assertFalse(protectedArchive.contains("me/eren/demo/InternalHelper.class"));
    }

    @Test
    void paperPluginLoaderBootstrapperAndEnumConstantsPreserved() {
        byte[] mainCls = buildSimpleClass("me/eren/p/Main", "org/bukkit/plugin/java/JavaPlugin");
        byte[] loaderCls = buildSimpleClass("me/eren/p/MyLoader", "java/lang/Object");
        byte[] bootCls = buildSimpleClass("me/eren/p/MyBoot", "java/lang/Object");
        byte[] enumCls = buildEnumClass("me/eren/p/Mode", "ACTIVE");
        byte[] paperYml = "name: P\nversion: 1.0.0\nmain: me.eren.p.Main\nloader: me.eren.p.MyLoader\nbootstrapper: me.eren.p.MyBoot\n"
                .getBytes(StandardCharsets.UTF_8);

        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("paper-plugin.yml", paperYml, false, 0L),
                new JarEntryData("me/eren/p/Main.class", mainCls, false, 0L),
                new JarEntryData("me/eren/p/MyLoader.class", loaderCls, false, 0L),
                new JarEntryData("me/eren/p/MyBoot.class", bootCls, false, 0L),
                new JarEntryData("me/eren/p/Mode.class", enumCls, false, 0L)
        ));

        AnalysisResult res = new AnalysisEngine().analyze(archive);
        assertEquals(SafetyClassification.PRESERVE, res.getClass("me/eren/p/Main").classSymbol().classification());
        assertEquals(SafetyClassification.PRESERVE, res.getClass("me/eren/p/MyLoader").classSymbol().classification());
        assertEquals(SafetyClassification.PRESERVE, res.getClass("me/eren/p/MyBoot").classSymbol().classification());
        assertEquals(SafetyClassification.PRESERVE, res.getClass("me/eren/p/Mode").fields().get("ACTIVELme/eren/p/Mode;").classification());
    }

    @Test
    void reflectivelyLoadedBridgeClassesAndMethodsArePreserved(@TempDir Path tmp) throws Exception {
        byte[] mainCls = buildReflectiveCallerClass("me/eren/demo/Main", "me.eren.demo.bridge.PacketBridge", "register");
        byte[] bridgeCls = buildBridgeClass("me/eren/demo/bridge/PacketBridge", "register");
        byte[] internalCls = buildSimpleClass("me/eren/demo/InternalOnly", "java/lang/Object");
        byte[] pluginYml = "name: Demo\nversion: 1.0.0\nmain: me.eren.demo.Main\n".getBytes(StandardCharsets.UTF_8);

        Path inJar = tmp.resolve("refl-demo.jar");
        Path outJar = tmp.resolve("refl-demo-protected.jar");
        JarWriter.write(new JarArchive(List.of(
                new JarEntryData("plugin.yml", pluginYml, false, 0L),
                new JarEntryData("me/eren/demo/Main.class", mainCls, false, 0L),
                new JarEntryData("me/eren/demo/bridge/PacketBridge.class", bridgeCls, false, 0L),
                new JarEntryData("me/eren/demo/InternalOnly.class", internalCls, false, 0L)
        )), inJar);

        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.reporting.enabled = false;
        new AzObfuscatorEngine().protect(inJar, outJar, cfg);

        JarArchive protectedArchive = JarReader.read(outJar);
        assertTrue(protectedArchive.contains("me/eren/demo/bridge/PacketBridge.class"));
        assertFalse(protectedArchive.contains("me/eren/demo/InternalOnly.class"));

        Class<?> loaded = new ByteArrayClassLoader().define(
                "me.eren.demo.bridge.PacketBridge",
                protectedArchive.get("me/eren/demo/bridge/PacketBridge.class").orElseThrow().bytes()
        );
        assertEquals("ok", loaded.getMethod("register").invoke(null));
    }

    @Test
    void shrinkRemovesDeadClassesMetadataAndFilteredNatives(@TempDir Path tmp) throws Exception {
        byte[] mainCls = buildReflectiveCallerClass("me/eren/shrink/Main", "me.eren.shrink.UsedHelper", "ping");
        byte[] usedCls = buildBridgeClass("me/eren/shrink/UsedHelper", "ping");
        byte[] deadCls = buildSimpleClass("me/eren/shrink/UnusedDeadClass", "java/lang/Object");
        byte[] svcCls = buildSimpleClass("me/eren/shrink/ServiceImpl", "java/lang/Object");
        byte[] pluginYml = "name: ShrinkDemo\nversion: 1.0.0\nmain: me.eren.shrink.Main\n".getBytes(StandardCharsets.UTF_8);

        Path inJar = tmp.resolve("shrink-in.jar");
        Path outJar = tmp.resolve("shrink-out.jar");
        JarWriter.write(new JarArchive(List.of(
                new JarEntryData("plugin.yml", pluginYml, false, 0L),
                new JarEntryData("README.md", "bloat".repeat(200).getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("META-INF/maven/demo/pom.xml", "<project/>".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("META-INF/services/com.example.Spi", "me.eren.shrink.ServiceImpl\n".getBytes(StandardCharsets.UTF_8), false, 0L),
                new JarEntryData("org/sqlite/native/Linux/x86_64/libsqlitejdbc.so", new byte[1024], false, 0L),
                new JarEntryData("org/sqlite/native/FreeBSD/x86_64/libsqlitejdbc.so", new byte[4096], false, 0L),
                new JarEntryData("me/eren/shrink/Main.class", mainCls, false, 0L),
                new JarEntryData("me/eren/shrink/UsedHelper.class", usedCls, false, 0L),
                new JarEntryData("me/eren/shrink/UnusedDeadClass.class", deadCls, false, 0L),
                new JarEntryData("me/eren/shrink/ServiceImpl.class", svcCls, false, 0L)
        )), inJar);

        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.reporting.enabled = false;
        cfg.protection.shrink.enabled = true;
        cfg.protection.shrink.compressionLevel = 9;
        cfg.protection.shrink.removeUnusedClasses = true;
        cfg.protection.shrink.stripMetadataFiles = true;
        cfg.protection.shrink.keepNativePlatforms = List.of("Linux/x86_64");
        new AzObfuscatorEngine().protect(inJar, outJar, cfg);

        JarArchive out = JarReader.read(outJar);
        assertTrue(out.contains("me/eren/shrink/Main.class"));
        assertTrue(out.contains("me/eren/shrink/UsedHelper.class"));
        assertFalse(out.contains("me/eren/shrink/UnusedDeadClass.class"));
        assertFalse(out.contains("README.md"));
        assertFalse(out.contains("META-INF/maven/demo/pom.xml"));
        assertTrue(out.contains("META-INF/services/com.example.Spi"));
        assertTrue(out.contains("org/sqlite/native/Linux/x86_64/libsqlitejdbc.so"));
        assertFalse(out.contains("org/sqlite/native/FreeBSD/x86_64/libsqlitejdbc.so"));
    }

    private static byte[] buildReflectiveCallerClass(String name, String targetFqcn, String methodName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "org/bukkit/plugin/java/JavaPlugin", null);
        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "org/bukkit/plugin/java/JavaPlugin", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "onEnable", "()V", null, null);
        mv.visitCode();
        mv.visitLdcInsn(targetFqcn);
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Class", "forName", "(Ljava/lang/String;)Ljava/lang/Class;", false);
        mv.visitLdcInsn(methodName);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Class");
        mv.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getMethod", "(Ljava/lang/String;[Ljava/lang/Class;)Ljava/lang/reflect/Method;", false);
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildBridgeClass(String name, String methodName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(1, 1);
        init.visitEnd();

        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, methodName, "()Ljava/lang/String;", null, null);
        mv.visitCode();
        mv.visitLdcInsn("ok");
        mv.visitInsn(Opcodes.ARETURN);
        mv.visitMaxs(1, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildSimpleClass(String name, String superName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, superName, null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, superName, "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(1, 1);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildCalcClass(String name) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "add", "(II)I", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ILOAD, 0);
        mv.visitVarInsn(Opcodes.ILOAD, 1);
        mv.visitInsn(Opcodes.IADD);
        mv.visitInsn(Opcodes.IRETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] buildEnumClass(String name, String constant) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_ENUM, name, null, "java/lang/Enum", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM, constant, "L" + name + ";", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static final class ByteArrayClassLoader extends ClassLoader {
        Class<?> define(String name, byte[] bytes) {
            return defineClass(name, bytes, 0, bytes.length);
        }
    }
}
