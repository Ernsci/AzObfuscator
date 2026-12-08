package studio.azstudio.azobfuscator.app;

import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;
import studio.azstudio.azobfuscator.archive.ArchiveInspector;
import studio.azstudio.azobfuscator.archive.ArchiveSummary;
import studio.azstudio.azobfuscator.core.AzObfuscatorEngine;
import studio.azstudio.azobfuscator.core.ProcessingResult;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.core.config.ConfigManager;

import java.nio.file.Path;
import java.util.concurrent.Callable;

@Command(
        name = "azobfuscator",
        mixinStandardHelpOptions = true,
        versionProvider = AzObfuscatorCli.VersionProvider.class,
        description = "AzObfuscator - Advanced Java Bytecode Protection Engine by AzStudio.",
        subcommands = {
                AzObfuscatorCli.AnalyzeCommand.class,
                AzObfuscatorCli.ProtectCommand.class,
                AzObfuscatorCli.VerifyCommand.class,
                AzObfuscatorCli.Report.class
        }
)
public final class AzObfuscatorCli implements Callable<Integer> {

    @Override
    public Integer call() {
        CommandLine.usage(this, System.out);
        return 0;
    }

    public static void main(String[] args) {
        int exit = new CommandLine(new AzObfuscatorCli())
                .setCaseInsensitiveEnumValuesAllowed(true)
                .execute(args);
        System.exit(exit);
    }

    static void printBanner() {
        String version = VersionProvider.currentVersion();
        System.out.println("AzObfuscator v" + version);
        System.out.println("Developed by AzStudio");
        System.out.println();
    }

    static AzObfuscatorConfig loadConfig(Path configPath) throws Exception {
        ConfigManager manager = new ConfigManager();
        AzObfuscatorConfig config = configPath == null ? AzObfuscatorConfig.defaults() : manager.load(configPath);
        manager.validate(config);
        return config;
    }

    static void printSummary(ArchiveSummary summary, String platform) {
        System.out.println("Platform:  " + (platform == null ? "unknown" : platform));
        System.out.println("Java:      " + String.join(", ", summary.javaVersions().isEmpty() ? java.util.List.of("unknown") : summary.javaVersions()));
        System.out.println("Classes:   " + summary.classFiles());
        System.out.println("Resources: " + summary.resourceFiles());
        System.out.println("Entries:   " + summary.totalEntries());
        if (summary.mainClass() != null) {
            System.out.println("Main:      " + summary.mainClass());
        }
        System.out.println("Signed:    " + (summary.signed() ? "yes" : "no"));
    }

    static void printAnalysis(studio.azstudio.azobfuscator.analysis.AnalysisResult analysis) {
        if (analysis == null) return;
        int classes = analysis.classes().size();
        int methods = 0;
        int fields = 0;
        int safe = 0;
        int caution = 0;
        int preserve = 0;
        for (studio.azstudio.azobfuscator.analysis.ClassAnalysis ca : analysis.classes().values()) {
            methods += ca.methods().size();
            fields += ca.fields().size();
            for (studio.azstudio.azobfuscator.analysis.SymbolRecord r : ca.methods().values()) {
                switch (r.classification()) { case SAFE -> safe++; case CAUTION -> caution++; case PRESERVE -> preserve++; }
            }
            for (studio.azstudio.azobfuscator.analysis.SymbolRecord r : ca.fields().values()) {
                switch (r.classification()) { case SAFE -> safe++; case CAUTION -> caution++; case PRESERVE -> preserve++; }
            }
            switch (ca.classSymbol().classification()) { case SAFE -> safe++; case CAUTION -> caution++; case PRESERVE -> preserve++; }
        }
        System.out.println("Symbols:   " + (classes + methods + fields) + " (classes=" + classes + ", methods=" + methods + ", fields=" + fields + ")");
        System.out.println("Safety:    SAFE=" + safe + " CAUTION=" + caution + " PRESERVE=" + preserve);
        int shown = 0;
        for (String warning : analysis.warnings()) {
            if (shown >= 10) {
                System.out.println("[WARN] ... (" + (analysis.warnings().size() - shown) + " more)");
                break;
            }
            System.out.println("[WARN] " + warning);
            shown++;
        }
    }

    @Command(name = "analyze", description = "Analyze a JAR and report detected metadata and class versions.")
    static final class AnalyzeCommand implements Callable<Integer> {

        @Parameters(index = "0", paramLabel = "INPUT", description = "Input JAR file.")
        private Path input;

        @Option(names = "--config", paramLabel = "FILE", description = "YAML configuration file.")
        private Path configPath;

        @Override
        public Integer call() {
            try {
                printBanner();
                System.out.println("[INFO] Loading input JAR...");
                AzObfuscatorConfig config = loadConfig(configPath);
                AzObfuscatorEngine engine = new AzObfuscatorEngine();
                System.out.println("[INFO] Analyzing archive...");
                ProcessingResult result = engine.analyze(input, config);

                System.out.println();
                System.out.println("[SUCCESS] Analysis completed.");
                System.out.println();
                System.out.println("Input:     " + result.inputPath().toAbsolutePath().normalize());
                printSummary(result.summary(), result.platform());
                printAnalysis(result.analysis());
                return 0;
            } catch (Exception e) {
                System.err.println("[ERROR] " + e.getMessage());
                return 1;
            }
        }
    }

    @Command(name = "protect", description = "Protect a JAR with configured AzObfuscator transformations and write a verified output JAR.")
    static final class ProtectCommand implements Callable<Integer> {

        @Parameters(index = "0", paramLabel = "INPUT", description = "Input JAR file.")
        private Path input;

        @Option(names = {"-o", "--output"}, paramLabel = "FILE", description = "Output JAR file. Default: <input>-protected.jar")
        private Path output;

        @Option(names = "--config", paramLabel = "FILE", description = "YAML configuration file.")
        private Path configPath;

        @Option(names = "--profile", paramLabel = "PLATFORM", description = "Minecraft platform profile (auto, bukkit, spigot, paper, folia, purpur, pufferfish, leaves, custom).")
        private String profile;

        @Option(names = "--level", paramLabel = "LEVEL", description = "Protection level (balanced, strong, maximum).")
        private String level;

        @Option(names = {"-cp", "--classpath"}, paramLabel = "JAR", description = "External library JAR(s) such as Paper/Spigot API for accurate bytecode frame verification.")
        private java.util.List<Path> classpath;

        @Option(names = "--overwrite", description = "Overwrite output file if it exists.")
        private boolean overwrite;

        @Option(names = "--shrink", description = "Shrink output JAR (level-9 compression, unused class removal, metadata stripping).")
        private boolean shrink;

        @Option(names = "--keep-natives", split = ",", paramLabel = "PLATFORM", description = "Keep only matching native library platforms (e.g. Linux/x86_64,Windows/x86_64).")
        private java.util.List<String> keepNatives;

        @Override
        public Integer call() {
            try {
                printBanner();
                System.out.println("[INFO] Loading input JAR...");
                AzObfuscatorConfig config = loadConfig(configPath);
                applyOverrides(config);
                Path outputPath = resolveOutputPath(input, output, config);
                AzObfuscatorEngine engine = new AzObfuscatorEngine();

                System.out.println("[INFO] Detecting Java version...");
                System.out.println("[INFO] Detecting Minecraft platform...");
                System.out.println("[INFO] Analyzing classes...");
                System.out.println("[INFO] Generating mappings...");
                ProcessingResult result = engine.protect(input, outputPath, config);
                System.out.println("[INFO] Verifying output...");
                System.out.println();
                System.out.println("[SUCCESS] Protection completed.");
                System.out.println();
                System.out.println("Input:     " + result.inputPath().toAbsolutePath().normalize());
                System.out.println("Output:    " + result.outputPath().toAbsolutePath().normalize());
                printSummary(result.summary(), result.platform());
                printAnalysis(result.analysis());
                if (result.mappings() != null) {
                    System.out.println("Mappings:  " + result.mappings().size() +
                            " (classes=" + result.mappings().classes().size() +
                            ", methods=" + result.mappings().methods().size() +
                            ", fields=" + result.mappings().fields().size() +
                            ", packages=" + result.mappings().packages().size() + ")");
                }
                System.out.println("Profile:   " + config.profile.protection);
                long inBytes = java.nio.file.Files.size(result.inputPath());
                long outBytes = java.nio.file.Files.size(result.outputPath());
                double pct = inBytes > 0 ? ((double) (outBytes - inBytes) / (double) inBytes) * 100.0 : 0.0;
                System.out.printf(java.util.Locale.ROOT, "Size:      %s -> %s (%+.1f%%)%n", formatBytes(inBytes), formatBytes(outBytes), pct);
                System.out.println("Note:      " + result.message());
                return 0;
            } catch (Exception e) {
                System.err.println("[ERROR] " + e.getMessage());
                return 1;
            }
        }

        private void applyOverrides(AzObfuscatorConfig config) {
            if (profile != null && !profile.isBlank()) {
                config.profile.platform = profile;
            }
            if (level != null && !level.isBlank()) {
                config.profile.protection = level;
            }
            if (overwrite) {
                config.output.overwrite = true;
            }
            if (shrink || (keepNatives != null && !keepNatives.isEmpty())) {
                if (config.protection.shrink == null) {
                    config.protection.shrink = new studio.azstudio.azobfuscator.core.config.ProtectionConfig.ShrinkConfig();
                }
                config.protection.shrink.enabled = true;
                if (keepNatives != null && !keepNatives.isEmpty()) {
                    config.protection.shrink.keepNativePlatforms = new java.util.ArrayList<>(keepNatives);
                }
            }
            if (classpath != null && !classpath.isEmpty()) {
                if (config.compatibility == null) {
                    config.compatibility = new studio.azstudio.azobfuscator.core.config.CompatibilityConfig();
                }
                if (config.compatibility.classpath == null) {
                    config.compatibility.classpath = new java.util.ArrayList<>();
                }
                for (Path p : classpath) {
                    config.compatibility.classpath.add(p.toAbsolutePath().normalize().toString());
                }
            }
        }

        private static String formatBytes(long bytes) {
            if (bytes < 1024) return bytes + " B";
            if (bytes < 1024 * 1024) return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
            return String.format(java.util.Locale.ROOT, "%.2f MB", bytes / (1024.0 * 1024.0));
        }

        private static Path resolveOutputPath(Path input, Path output, AzObfuscatorConfig config) {
            if (output != null) {
                return output;
            }
            if (config.output.jar != null && !config.output.jar.isBlank()) {
                return Path.of(config.output.jar);
            }
            String fileName = input.getFileName().toString();
            int dot = fileName.lastIndexOf('.');
            String base = dot > 0 ? fileName.substring(0, dot) : fileName;
            String ext = dot > 0 ? fileName.substring(dot) : ".jar";
            return input.toAbsolutePath().getParent().resolve(base + "-protected" + ext);
        }
    }

    @Command(name = "verify", description = "Verify a JAR archive for basic structural and bytecode-header validity.")
    static final class VerifyCommand implements Callable<Integer> {

        @Parameters(index = "0", paramLabel = "JAR", description = "JAR file to verify.")
        private Path input;

        @Override
        public Integer call() {
            try {
                printBanner();
                System.out.println("[INFO] Verifying archive...");
                studio.azstudio.azobfuscator.verification.VerificationResult result = studio.azstudio.azobfuscator.verification.ArchiveVerifier.verify(input);
                if (!result.warnings().isEmpty()) {
                    for (String warning : result.warnings()) {
                        System.out.println("[WARN] " + warning);
                    }
                }
                if (!result.success()) {
                    for (String error : result.errors()) {
                        System.err.println("[ERROR] " + error);
                    }
                    System.err.println();
                    System.err.println("[FAILED] Verification failed.");
                    return 2;
                }
                System.out.println();
                System.out.println("[SUCCESS] Verification passed.");
                return 0;
            } catch (Exception e) {
                System.err.println("[ERROR] " + e.getMessage());
                return 1;
            }
        }
    }

    @CommandLine.Command(name = "report", description = "Analyze a JAR and print/write a JSON report.")
    static final class Report implements Callable<Integer> {
        @CommandLine.Parameters(index = "0", description = "Input JAR to report on.")
        private Path input;

        @CommandLine.Option(names = {"-o", "--output"}, description = "Optional JSON report output path.")
        private Path output;

        @Override
        public Integer call() {
            try {
                printBanner();
                System.out.println("[INFO] Building report...");
                AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
                ProcessingResult result = new AzObfuscatorEngine().analyze(input.toAbsolutePath().normalize(), config);
                printAnalysis(result.analysis());
                if (output != null) {
                    java.util.Map<String, Object> report = studio.azstudio.azobfuscator.core.ReportWriter.buildReport(result, null, null);
                    studio.azstudio.azobfuscator.core.ReportWriter.writeReport(report, output.toAbsolutePath().normalize());
                    System.out.println("Report:    " + output.toAbsolutePath().normalize());
                }
                System.out.println();
                System.out.println("[SUCCESS] Report completed.");
                return 0;
            } catch (Exception e) {
                System.err.println("[ERROR] " + e.getMessage());
                return 1;
            }
        }
    }

    static final class VersionProvider implements CommandLine.IVersionProvider {
        @Override
        public String[] getVersion() {
            return new String[]{"AzObfuscator v" + currentVersion(), "Developed by AzStudio"};
        }

        static String currentVersion() {
            String impl = AzObfuscatorCli.class.getPackage() == null ? null : AzObfuscatorCli.class.getPackage().getImplementationVersion();
            return (impl == null || impl.isBlank()) ? "0.1.0-SNAPSHOT" : impl;
        }
    }
}
