package studio.azstudio.azobfuscator.core.config;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.List;

public class DependenciesConfig {
    @JsonProperty("default")
    public String defaultPolicy = "preserve";

    public List<String> include = new ArrayList<>(List.of("com.azstudio.internal.**"));
    public List<String> exclude = new ArrayList<>(List.of("org.bukkit.**", "io.papermc.**", "**.libs.**"));
}
