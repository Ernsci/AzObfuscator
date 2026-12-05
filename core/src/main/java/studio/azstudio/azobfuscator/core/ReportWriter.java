package studio.azstudio.azobfuscator.core;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.HexFormat;

public final class ReportWriter {
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private ReportWriter() {}

    public static Map<String, Object> buildReport(ProcessingResult result, JarArchive outputArchive, String buildId) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("tool", "AzObfuscator");
        root.put("version", "0.1.0-SNAPSHOT");
        root.put("generatedAt", Instant.now().toString());
        if (buildId != null && !buildId.isBlank()) root.put("buildId", buildId);
        root.put("input", result.inputPath() == null ? null : result.inputPath().toString());
        root.put("output", result.outputPath() == null ? null : result.outputPath().toString());
        root.put("platform", result.platform());
        root.put("signedInput", result.signedInput());
        if (result.summary() != null) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("classes", result.summary().classFiles());
            s.put("resources", result.summary().resourceFiles());
            s.put("entries", result.summary().totalEntries());
            s.put("mainClass", result.summary().mainClass());
            s.put("manifest", result.summary().pluginYaml() || result.summary().paperPluginYaml());
            root.put("archive", s);
        }
        if (result.analysis() != null) {
            Map<String, Object> a = new LinkedHashMap<>();
            int classes = result.analysis().classes().size();
            int methods = 0;
            int fields = 0;
            int safe = 0;
            int caution = 0;
            int preserve = 0;
            int reflection = 0;
            for (var ca : result.analysis().classes().values()) {
                reflection += ca.reflectionPatterns().size();
                for (var m : ca.methods().values()) {
                    methods++;
                    switch (m.classification()) {
                        case SAFE -> safe++;
                        case CAUTION -> caution++;
                        case PRESERVE -> preserve++;
                    }
                }
                for (var f : ca.fields().values()) {
                    fields++;
                    switch (f.classification()) {
                        case SAFE -> safe++;
                        case CAUTION -> caution++;
                        case PRESERVE -> preserve++;
                    }
                }
                // class symbol
                switch (ca.classSymbol().classification()) {
                    case SAFE -> safe++;
                    case CAUTION -> caution++;
                    case PRESERVE -> preserve++;
                }
            }
            a.put("symbols", classes + methods + fields);
            a.put("classes", classes);
            a.put("methods", methods);
            a.put("fields", fields);
            a.put("safe", safe);
            a.put("caution", caution);
            a.put("preserve", preserve);
            a.put("reflectionPatterns", reflection);
            root.put("analysis", a);
        }
        if (result.mappings() != null) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("total", result.mappings().size());
            m.put("classes", result.mappings().classes().size());
            m.put("methods", result.mappings().methods().size());
            m.put("fields", result.mappings().fields().size());
            m.put("packages", result.mappings().packages().size());
            root.put("mappings", m);
        }
        root.put("message", result.message());
        if (outputArchive != null) {
            root.put("outputSha256", sha256(outputArchive));
        }
        return root;
    }

    public static void writeReport(Map<String, Object> report, Path path) throws IOException {
        Path parent = path.toAbsolutePath().normalize().getParent();
        if (parent != null) Files.createDirectories(parent);
        MAPPER.writeValue(path.toFile(), report);
    }

    public static void writeIntegrityManifest(JarArchive archive, Path path, String buildId) throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("tool", "AzObfuscator");
        root.put("generatedAt", Instant.now().toString());
        if (buildId != null && !buildId.isBlank()) root.put("buildId", buildId);
        Map<String, String> entries = new LinkedHashMap<>();
        for (JarEntryData e : archive.entries()) {
            if (e.directory()) continue;
            entries.put(e.name(), sha256Bytes(e.bytes()));
        }
        root.put("entries", entries);
        Path parent = path.toAbsolutePath().normalize().getParent();
        if (parent != null) Files.createDirectories(parent);
        MAPPER.writeValue(path.toFile(), root);
    }

    public static String sha256(JarArchive archive) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            for (JarEntryData e : archive.entries()) {
                if (e.directory()) continue;
                md.update(e.name().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                md.update((byte) 0);
                md.update(e.bytes());
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (Exception e) {
            return "unavailable";
        }
    }

    private static String sha256Bytes(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception e) {
            return "unavailable";
        }
    }
}
