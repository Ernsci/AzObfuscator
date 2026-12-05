package studio.azstudio.azobfuscator.core;

import studio.azstudio.azobfuscator.analysis.AnalysisResult;
import studio.azstudio.azobfuscator.archive.ArchiveSummary;
import studio.azstudio.azobfuscator.mapping.MappingRegistry;

import java.nio.file.Path;

public record ProcessingResult(
        Path inputPath,
        Path outputPath,
        String platform,
        ArchiveSummary summary,
        boolean signedInput,
        String message,
        AnalysisResult analysis,
        MappingRegistry mappings
) {
}
