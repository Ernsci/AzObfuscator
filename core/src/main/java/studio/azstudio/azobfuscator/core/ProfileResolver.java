package studio.azstudio.azobfuscator.core;

import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;

import java.util.Locale;
import java.util.Set;

public final class ProfileResolver {
    private static final Set<String> SUPPORTED = Set.of(
            "auto", "bukkit", "spigot", "paper", "folia", "purpur", "pufferfish", "leaves", "custom"
    );

    private ProfileResolver() {}

    public static String normalize(String profile) {
        if (profile == null || profile.isBlank()) return "auto";
        String p = profile.trim().toLowerCase(Locale.ROOT);
        return SUPPORTED.contains(p) ? p : p;
    }

    public static boolean isSupported(String profile) {
        return SUPPORTED.contains(normalize(profile));
    }

    public static void apply(AzObfuscatorConfig config) {
        if (config == null || config.profile == null) return;
        String platform = normalize(config.profile.platform);
        if (!SUPPORTED.contains(platform)) {
            throw new IllegalArgumentException("Unsupported platform profile: " + config.profile.platform + ". Supported: " + SUPPORTED);
        }
        config.profile.platform = platform;

        String level = config.profile.protection == null ? "balanced" : config.profile.protection.trim().toLowerCase(Locale.ROOT);
        if (!Set.of("balanced", "strong", "maximum").contains(level)) level = "balanced";
        config.profile.protection = level;

        // Conservative defaults: all known Minecraft server profiles preserve plugin contracts/reflection.
        if (!"custom".equals(platform)) {
            if (config.compatibility != null) {
                config.compatibility.preserveMainClass = true;
                config.compatibility.preserveReflection = true;
                config.compatibility.preserveResources = true;
                config.compatibility.preserveServiceLoader = true;
            }
        }

        // Protection level presets (only adjust existing real knobs; no fake transforms).
        if ("balanced".equals(level)) {
            // defaults already balanced
        } else if ("strong".equals(level)) {
            config.protection.strings.enabled = true;
            config.protection.constants.enabled = true;
            config.protection.metadata.removeSourceFile = true;
            config.protection.metadata.removeLocalVariables = true;
        } else if ("maximum".equals(level)) {
            config.protection.strings.enabled = true;
            config.protection.constants.enabled = true;
            config.protection.metadata.removeSourceFile = true;
            config.protection.metadata.removeLocalVariables = true;
            config.protection.metadata.removeLineNumbers = true;
            // control-flow remains opt-in/risky; do not force on even at maximum.
        }
    }

    public static Set<String> supported() {
        return SUPPORTED;
    }
}
