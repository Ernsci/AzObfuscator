package studio.azstudio.azobfuscator.core.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

public final class ConfigManager {

    private static final Set<String> PLATFORMS = Set.of("auto", "bukkit", "spigot", "paper", "folia", "purpur", "pufferfish", "leaves", "custom");
    private static final Set<String> PROTECTION_LEVELS = Set.of("balanced", "strong", "maximum");
    private static final Set<String> SIGNATURE_MODES = Set.of("remove", "preserve");

    private final ObjectMapper mapper;

    public ConfigManager() {
        this.mapper = new ObjectMapper(new YAMLFactory());
        this.mapper.setPropertyNamingStrategy(PropertyNamingStrategies.KEBAB_CASE);
        this.mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
    }

    public AzObfuscatorConfig load(Path path) throws IOException {
        if (path == null) {
            throw new IOException("Configuration path is required");
        }
        if (!Files.exists(path)) {
            throw new IOException("Configuration file does not exist: " + path);
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Configuration path is not a file: " + path);
        }
        try {
            AzObfuscatorConfig config = mapper.readValue(path.toFile(), AzObfuscatorConfig.class);
            if (config == null) {
                config = AzObfuscatorConfig.defaults();
            }
            normalize(config);
            validate(config);
            return config;
        } catch (IOException e) {
            throw new IOException("Failed to load configuration: " + e.getMessage(), e);
        }
    }

    public void validate(AzObfuscatorConfig config) throws IOException {
        if (config == null) {
            throw new IOException("Configuration is missing");
        }
        normalize(config);

        if (config.java.minimumRuntime < 21) {
            throw new IOException("java.minimumRuntime must be >= 21");
        }
        if (config.java.inputDetection == null || !config.java.inputDetection.equalsIgnoreCase("auto")) {
            throw new IOException("java.inputDetection must be 'auto' in Phase 1");
        }
        if (config.java.downgrade) {
            throw new IOException("java.downgrade is not supported; AzObfuscator never silently downgrades bytecode");
        }
        if (!config.java.preserveOriginalVersion) {
            throw new IOException("java.preserveOriginalVersion must be true in Phase 1");
        }

        if (!PLATFORMS.contains(config.profile.platform.toLowerCase(Locale.ROOT))) {
            throw new IOException("Unsupported profile.platform: " + config.profile.platform);
        }
        if (!PROTECTION_LEVELS.contains(config.profile.protection.toLowerCase(Locale.ROOT))) {
            throw new IOException("Unsupported profile.protection: " + config.profile.protection);
        }
        if (!SIGNATURE_MODES.contains(config.signatures.mode.toLowerCase(Locale.ROOT))) {
            throw new IOException("Unsupported signatures.mode: " + config.signatures.mode);
        }

        if (config.input.jar != null && config.input.jar.isBlank()) {
            throw new IOException("input.jar must not be blank");
        }
        if (config.output.jar != null && config.output.jar.isBlank()) {
            throw new IOException("output.jar must not be blank");
        }
        if (!Set.of("preserve").contains(config.dependencies.defaultPolicy.toLowerCase(Locale.ROOT))) {
            throw new IOException("Unsupported dependencies.default: " + config.dependencies.defaultPolicy + " (Phase 1 supports 'preserve')");
        }
        if (config.performance.threads < 0) {
            throw new IOException("performance.threads must be >= 0");
        }
    }

    private static void normalize(AzObfuscatorConfig config) {
        if (config.project == null) config.project = new ProjectConfig();
        if (config.input == null) config.input = new InputConfig();
        if (config.output == null) config.output = new OutputConfig();
        if (config.java == null) config.java = new JavaConfig();
        if (config.profile == null) config.profile = new ProfileConfig();
        if (config.protection == null) config.protection = new ProtectionConfig();
        if (config.compatibility == null) config.compatibility = new CompatibilityConfig();
        if (config.dependencies == null) config.dependencies = new DependenciesConfig();
        if (config.performance == null) config.performance = new PerformanceConfig();
        if (config.signatures == null) config.signatures = new SignatureConfig();
        if (config.verification == null) config.verification = new VerificationConfig();
        if (config.reporting == null) config.reporting = new ReportingConfig();

        if (config.profile.platform == null) config.profile.platform = "auto";
        if (config.profile.protection == null) config.profile.protection = "balanced";
        if (config.signatures.mode == null) config.signatures.mode = "remove";
        if (config.java.inputDetection == null) config.java.inputDetection = "auto";
        if (config.dependencies.defaultPolicy == null) config.dependencies.defaultPolicy = "preserve";
        if (config.dependencies.include == null) config.dependencies.include = new java.util.ArrayList<>();
        if (config.dependencies.exclude == null) config.dependencies.exclude = new java.util.ArrayList<>();
    }
}
