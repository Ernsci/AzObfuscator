package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.nio.charset.StandardCharsets;

public final class FrameworkAnalyzer {
    private FrameworkAnalyzer() {}

    public static void analyze(JarArchive archive, AnalysisResult result) {
        markMainClass(result);
        markPluginContracts(result);
        markServiceLoaderProviders(archive, result);
    }

    private static void markMainClass(AnalysisResult result) {
        String main = result.pluginMainClass();
        if (main == null || main.isBlank()) return;
        ClassAnalysis analysis = result.getClass(main);
        if (analysis == null) {
            result.addWarning("Main class declared in metadata was not found in JAR: " + main);
            return;
        }
        analysis.classSymbol().mark(SafetyClassification.PRESERVE, "Plugin main class declared in metadata");
        for (MethodNode method : analysis.classNode().methods) {
            SymbolRecord rec = analysis.methods().get(method.name + method.desc);
            if (rec == null) continue;
            if ("<init>".equals(method.name) || "<clinit>".equals(method.name)) {
                rec.mark(SafetyClassification.PRESERVE, "Main class constructor/static initializer");
            }
            if ("onEnable".equals(method.name) || "onDisable".equals(method.name) || "onLoad".equals(method.name)) {
                rec.mark(SafetyClassification.PRESERVE, "Bukkit plugin lifecycle method");
            }
        }
    }

    private static void markPluginContracts(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            ClassNode node = analysis.classNode();
            boolean bukkitType = extendsOrImplements(node, "org/bukkit/plugin/java/JavaPlugin")
                    || extendsOrImplements(node, "org/bukkit/event/Listener")
                    || extendsOrImplements(node, "org/bukkit/command/CommandExecutor")
                    || extendsOrImplements(node, "org/bukkit/command/TabCompleter")
                    || extendsOrImplements(node, "org/bukkit/command/TabExecutor");
            if (bukkitType) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Minecraft plugin framework type");
                // constructors and command/listener callbacks are framework-facing
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec == null) continue;
                    if ("<init>".equals(method.name) || "<clinit>".equals(method.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "Framework type constructor/static initializer");
                    }
                    if ("onCommand".equals(method.name) || "onTabComplete".equals(method.name)) {
                        rec.mark(SafetyClassification.PRESERVE, "Bukkit command callback");
                    }
                }
            }

            // enum values/valueOf are JVM/framework sensitive
            if ((node.access & org.objectweb.asm.Opcodes.ACC_ENUM) != 0) {
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "Enum type");
                for (MethodNode method : node.methods) {
                    SymbolRecord rec = analysis.methods().get(method.name + method.desc);
                    if (rec != null && ("values".equals(method.name) || "valueOf".equals(method.name) || "<init>".equals(method.name) || "<clinit>".equals(method.name))) {
                        rec.mark(SafetyClassification.PRESERVE, "Enum synthetic/special method");
                    }
                }
            }
        }
    }

    private static void markServiceLoaderProviders(JarArchive archive, AnalysisResult result) {
        for (JarEntryData entry : archive.entries()) {
            if (entry.directory() || !entry.name().startsWith("META-INF/services/")) continue;
            String serviceName = entry.name().substring("META-INF/services/".length()).trim();
            if (serviceName.isEmpty()) continue;
            String content = new String(entry.bytes(), StandardCharsets.UTF_8);
            for (String rawLine : content.split("\\R")) {
                String line = rawLine.trim();
                if (line.isEmpty() || line.startsWith("#")) continue;
                String internal = line.replace('.', '/');
                ClassAnalysis provider = result.getClass(internal);
                if (provider != null) {
                    provider.classSymbol().mark(SafetyClassification.PRESERVE, "ServiceLoader provider for " + serviceName);
                    for (MethodNode method : provider.classNode().methods) {
                        SymbolRecord rec = provider.methods().get(method.name + method.desc);
                        if (rec != null && ("<init>".equals(method.name) || "<clinit>".equals(method.name))) {
                            rec.mark(SafetyClassification.PRESERVE, "ServiceLoader provider constructor/static initializer");
                        }
                    }
                }
            }
        }
    }

    private static boolean extendsOrImplements(ClassNode node, String internalName) {
        if (internalName.equals(node.superName)) return true;
        return node.interfaces != null && node.interfaces.contains(internalName);
    }
}
