package studio.azstudio.azobfuscator.core;

import studio.azstudio.azobfuscator.analysis.AnalysisEngine;
import studio.azstudio.azobfuscator.analysis.AnalysisResult;
import studio.azstudio.azobfuscator.archive.ArchiveInspector;
import studio.azstudio.azobfuscator.archive.ArchiveSummary;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.archive.JarWriter;
import studio.azstudio.azobfuscator.archive.SignatureHandler;
import studio.azstudio.azobfuscator.archive.SignatureMode;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.mapping.MappingExporter;
import studio.azstudio.azobfuscator.mapping.MappingGenerator;
import studio.azstudio.azobfuscator.mapping.MappingRegistry;
import studio.azstudio.azobfuscator.mapping.MappingValidator;
import studio.azstudio.azobfuscator.mapping.RenamingOptions;
import studio.azstudio.azobfuscator.protection.ClassHierarchyResolver;
import studio.azstudio.azobfuscator.protection.rename.RenamingTransformer;
import studio.azstudio.azobfuscator.protection.strings.ValueProtectionTransformer;
import studio.azstudio.azobfuscator.protection.metadata.MetadataTransformer;
import studio.azstudio.azobfuscator.protection.controlflow.ControlFlowTransformer;
import studio.azstudio.azobfuscator.protection.reference.ReferenceTransformer;
import studio.azstudio.azobfuscator.protection.shrink.ShrinkTransformer;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;
import studio.azstudio.azobfuscator.verification.VerificationResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

public final class AzObfuscatorEngine {

    private final AnalysisEngine analysisEngine = new AnalysisEngine();

    public ProcessingResult analyze(Path inputPath, AzObfuscatorConfig config) throws IOException {
        Objects.requireNonNull(inputPath, "inputPath");
        Objects.requireNonNull(config, "config");
        ProfileResolver.apply(config);
        JarArchive archive = JarReader.read(inputPath);
        ArchiveSummary summary = ArchiveInspector.inspect(archive);
        AnalysisResult analysis = analysisEngine.analyze(archive, dependencyRules(config));
        String platform = resolvePlatform(config, summary, analysis);
        return new ProcessingResult(inputPath, null, platform, summary, summary.signed(),
                "Analysis completed.", analysis, null);
    }

    public ProcessingResult protect(Path inputPath, Path outputPath, AzObfuscatorConfig config) throws IOException {
        Objects.requireNonNull(inputPath, "inputPath");
        Objects.requireNonNull(outputPath, "outputPath");
        Objects.requireNonNull(config, "config");
        ProfileResolver.apply(config);

        Path normalizedInput = inputPath.toAbsolutePath().normalize();
        Path normalizedOutput = outputPath.toAbsolutePath().normalize();
        if (normalizedInput.equals(normalizedOutput)) {
            throw new IOException("Output JAR must be different from input JAR");
        }
        if (Files.exists(normalizedOutput) && !config.output.overwrite) {
            throw new IOException("Output file already exists: " + normalizedOutput + " (set output.overwrite=true or choose a different output)");
        }

        JarArchive archive = JarReader.read(normalizedInput);
        ArchiveSummary summary = ArchiveInspector.inspect(archive);
        AnalysisResult analysis = analysisEngine.analyze(archive, dependencyRules(config));
        String platform = resolvePlatform(config, summary, analysis);

        MappingRegistry existing = null;
        if (config.reporting != null && config.reporting.reuseMappings && config.reporting.mappingFile != null && !config.reporting.mappingFile.isBlank()) {
            Path mappingPath = Path.of(config.reporting.mappingFile);
            if (Files.exists(mappingPath)) {
                existing = studio.azstudio.azobfuscator.mapping.MappingImporter.load(mappingPath);
            }
        }
        MappingRegistry mappings = new MappingGenerator().generate(analysis, new RenamingOptions(
                config.protection.renaming.enabled,
                config.protection.renaming.classes,
                config.protection.renaming.methods,
                config.protection.renaming.fields,
                config.protection.renaming.packages
        ), existing);
        List<String> mappingErrors = MappingValidator.validate(mappings);
        if (!mappingErrors.isEmpty()) {
            throw new IOException("Mapping validation failed: " + String.join("; ", mappingErrors));
        }

        JarArchive transformed = mappings.isEmpty() ? archive : new RenamingTransformer().apply(archive, mappings);

        List<Path> classpathJars = new java.util.ArrayList<>();
        if (config.compatibility != null && config.compatibility.classpath != null) {
            for (String cp : config.compatibility.classpath) {
                if (cp != null && !cp.isBlank()) {
                    classpathJars.add(Path.of(cp.trim()));
                }
            }
        }
        ClassHierarchyResolver hierarchy = new ClassHierarchyResolver(transformed, classpathJars);

        Random random = new Random();
        int buildKey = random.nextInt();
        java.util.List<String> depExcludes = (config.dependencies != null && config.dependencies.exclude != null) ? config.dependencies.exclude : java.util.List.of();
        java.util.List<String> stringExcludes = merge(config.protection.strings == null ? java.util.List.of() : config.protection.strings.excludePackages, depExcludes);
        java.util.List<String> constExcludes = merge(config.protection.constants == null ? java.util.List.of() : config.protection.constants.excludePackages, depExcludes);
        ValueProtectionTransformer.Options vp = new ValueProtectionTransformer.Options(
                config.protection.strings != null && config.protection.strings.enabled,
                config.protection.strings == null || config.protection.strings.selective,
                config.protection.strings != null && config.protection.strings.caching,
                stringExcludes,
                config.protection.strings == null ? java.util.List.of() : config.protection.strings.excludeMethods,
                config.protection.constants != null && config.protection.constants.enabled,
                config.protection.constants == null || config.protection.constants.integers,
                constExcludes,
                config.protection.constants == null ? java.util.List.of() : config.protection.constants.excludeMethods
        );
        transformed = new ValueProtectionTransformer().apply(transformed, vp, buildKey, random, hierarchy);

        ControlFlowTransformer.Options cf = new ControlFlowTransformer.Options(
                config.protection.controlFlow != null && config.protection.controlFlow.enabled,
                config.protection.controlFlow == null || config.protection.controlFlow.light
        );
        transformed = new ControlFlowTransformer().apply(transformed, cf, hierarchy);

        ReferenceTransformer.Options ref = new ReferenceTransformer.Options(
                config.protection.references != null && config.protection.references.enabled,
                config.protection.references == null || config.protection.references.indirection
        );
        transformed = new ReferenceTransformer().apply(transformed, ref, hierarchy);

        MetadataTransformer.Options meta = new MetadataTransformer.Options(
                config.protection.metadata != null && (config.protection.metadata.removeSourceFile || config.protection.metadata.removeLocalVariables || config.protection.metadata.removeLineNumbers || !config.protection.metadata.preserveSignatures || !config.protection.metadata.preserveAnnotations),
                config.protection.metadata != null && config.protection.metadata.removeSourceFile,
                config.protection.metadata != null && config.protection.metadata.removeLocalVariables,
                config.protection.metadata != null && config.protection.metadata.removeLineNumbers,
                config.protection.metadata == null || config.protection.metadata.preserveAnnotations,
                config.protection.metadata == null || config.protection.metadata.preserveSignatures
        );
        transformed = new MetadataTransformer().apply(transformed, meta);

        boolean shrinkEnabled = config.protection.shrink != null && config.protection.shrink.enabled;
        if (shrinkEnabled) {
            java.util.Set<String> shrinkRoots = new java.util.HashSet<>();
            for (studio.azstudio.azobfuscator.analysis.ClassAnalysis ca : analysis.classes().values()) {
                if (ca.classSymbol().classification() == studio.azstudio.azobfuscator.analysis.SafetyClassification.PRESERVE) {
                    String mapped = mappings.classes().get(ca.internalName());
                    shrinkRoots.add(mapped != null ? mapped : ca.internalName());
                }
            }
            ShrinkTransformer.Options shrinkOpts = new ShrinkTransformer.Options(
                    true,
                    config.protection.shrink.removeUnusedClasses,
                    config.protection.shrink.stripMetadataFiles,
                    config.protection.shrink.keepNativePlatforms,
                    shrinkRoots
            );
            transformed = new ShrinkTransformer().apply(transformed, shrinkOpts);
        }

        SignatureMode signatureMode = parseSignatureMode(config.signatures.mode);
        JarArchive outputArchive = SignatureHandler.apply(transformed, signatureMode);

        safetyChecks(summary, outputArchive, mappings, config);

        Path parent = normalizedOutput.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = Files.createTempFile(parent == null ? Path.of(".") : parent,
                normalizedOutput.getFileName().toString(), ".tmp");
        try {
            int compressionLevel = shrinkEnabled
                    ? config.protection.shrink.compressionLevel
                    : java.util.zip.Deflater.DEFAULT_COMPRESSION;
            JarWriter.write(outputArchive, temp, compressionLevel);
            VerificationResult verification = ArchiveVerifier.verify(temp);
            if (!verification.success()) {
                throw new IOException("Output verification failed: " + String.join("; ", verification.errors()));
            }
            move(temp, normalizedOutput);
        } catch (Exception e) {
            Files.deleteIfExists(temp);
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException("Failed to protect JAR: " + e.getMessage(), e);
        }

        Path mappingPath = null;
        if (config.reporting.enabled && config.reporting.mappingFile != null && !config.reporting.mappingFile.isBlank()) {
            mappingPath = resolveRelative(normalizedOutput, config.reporting.mappingFile);
            MappingExporter.export(mappings, mappingPath);
        }

        String buildId = (config.protection.integrity != null && config.protection.integrity.buildId != null && !config.protection.integrity.buildId.isBlank())
                ? config.protection.integrity.buildId
                : Integer.toHexString(buildKey);
        if (config.reporting.enabled && config.reporting.reportFile != null && !config.reporting.reportFile.isBlank()) {
            Path reportPath = resolveRelative(normalizedOutput, config.reporting.reportFile);
            ReportWriter.writeReport(ReportWriter.buildReport(new ProcessingResult(normalizedInput, normalizedOutput, platform, summary, summary.signed(), "Protection completed.", analysis, mappings), outputArchive, buildId), reportPath);
        }
        if (config.protection.integrity != null && config.protection.integrity.enabled && config.protection.integrity.manifest) {
            Path manifestPath = resolveRelative(normalizedOutput, "az-integrity.json");
            ReportWriter.writeIntegrityManifest(outputArchive, manifestPath, buildId);
        }

        boolean valueProtection = (config.protection.strings != null && config.protection.strings.enabled)
                || (config.protection.constants != null && config.protection.constants.enabled && config.protection.constants.integers);
        boolean metadataCleaned = config.protection.metadata != null && (config.protection.metadata.removeSourceFile || config.protection.metadata.removeLocalVariables || config.protection.metadata.removeLineNumbers);
        String message;
        if (!mappings.isEmpty() && valueProtection) {
            message = "Protection completed (symbol renaming and value protection applied).";
        } else if (!mappings.isEmpty()) {
            message = "Protection completed (symbol renaming applied).";
        } else if (valueProtection) {
            message = "Protection completed (value protection applied).";
        } else if (metadataCleaned) {
            message = "Protection completed (metadata cleanup applied).";
        } else {
            message = "Protection completed (no eligible protection transformations applied).";
        }
        return new ProcessingResult(normalizedInput, normalizedOutput, platform, summary, summary.signed(),
                message, analysis, mappings);
    }

    private static Path resolveRelative(Path output, String configured) {
        Path p = Path.of(configured);
        if (p.isAbsolute()) return p.normalize();
        Path parent = output.toAbsolutePath().getParent();
        return (parent == null ? p : parent.resolve(p)).normalize();
    }

    private static String resolvePlatform(AzObfuscatorConfig config, ArchiveSummary summary, AnalysisResult analysis) {
        String configured = config.profile.platform;
        if (configured != null && !configured.isBlank() && !"auto".equalsIgnoreCase(configured)) {
            return configured.toLowerCase(Locale.ROOT);
        }
        if (analysis != null && analysis.detectedPlatform() != null && !"unknown".equals(analysis.detectedPlatform())) {
            return analysis.detectedPlatform();
        }
        return ArchiveInspector.detectPlatform(summary);
    }

    private static SignatureMode parseSignatureMode(String value) throws IOException {
        if (value == null) {
            return SignatureMode.REMOVE;
        }
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "remove" -> SignatureMode.REMOVE;
            case "preserve" -> SignatureMode.PRESERVE;
            default -> throw new IOException("Unsupported signature mode: " + value);
        };
    }

    private static java.util.List<String> merge(java.util.List<String> a, java.util.List<String> b) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        if (a != null) out.addAll(a);
        if (b != null) out.addAll(b);
        return out;
    }

    private static studio.azstudio.azobfuscator.analysis.DependencyRules dependencyRules(AzObfuscatorConfig config) {
        if (config == null) return studio.azstudio.azobfuscator.analysis.DependencyRules.defaults();
        var dep = config.dependencies;
        var keep = config.protection == null ? null : config.protection.keep;
        return new studio.azstudio.azobfuscator.analysis.DependencyRules(
                dep == null ? "preserve" : dep.defaultPolicy,
                dep == null ? java.util.List.of() : dep.include,
                dep == null ? java.util.List.of() : dep.exclude,
                keep == null ? java.util.List.of() : keep.classes,
                keep == null ? java.util.List.of() : keep.methods,
                keep == null ? java.util.List.of() : keep.annotations
        );
    }

    private static void safetyChecks(ArchiveSummary input, JarArchive output, MappingRegistry mappings, AzObfuscatorConfig config) throws IOException {
        if (config.compatibility != null && config.compatibility.preserveMainClass && input.mainClass() != null && !input.mainClass().isBlank()) {
            String main = input.mainClass().trim();
            String mapped = mappings == null ? main : mappings.mapClassName(main.replace('.', '/')).replace('/', '.');
            String mainPath = mapped.replace('.', '/') + ".class";
            boolean found = output.entries().stream().anyMatch(e -> !e.directory() && e.name().equals(mainPath));
            if (!found) {
                throw new IOException("Safety check failed: main class missing from output: " + mapped);
            }
        }
    }

    private static void move(Path temp, Path output) throws IOException {
        try {
            Files.move(temp, output, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(temp, output, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}