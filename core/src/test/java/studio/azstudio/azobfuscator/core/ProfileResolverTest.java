package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;

import static org.junit.jupiter.api.Assertions.*;

class ProfileResolverTest {

    @Test
    void supportsAllDeclaredMinecraftProfiles() {
        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        for (String p : new String[]{"auto","bukkit","spigot","paper","folia","purpur","pufferfish","leaves","custom"}) {
            config.profile.platform = p;
            ProfileResolver.apply(config);
            assertEquals(p, config.profile.platform);
        }
    }

    @Test
    void rejectsUnknownProfile() {
        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.profile.platform = "bedrock";
        assertThrows(IllegalArgumentException.class, () -> ProfileResolver.apply(config));
    }

    @Test
    void maximumLevelEnablesMetadataCleanupButNotControlFlow() {
        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.profile.platform = "paper";
        config.profile.protection = "maximum";
        config.protection.controlFlow.enabled = false;
        ProfileResolver.apply(config);
        assertTrue(config.protection.metadata.removeLineNumbers);
        assertFalse(config.protection.controlFlow.enabled);
    }
}
