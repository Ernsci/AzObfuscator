# Configuration

AzObfuscator uses YAML configuration. Unknown keys are rejected.

## Example

```yaml
project:
  name: "MyPlugin"
  version: "1.0.0"

input:
  path: "build/libs/MyPlugin.jar"

output:
  path: "build/libs/MyPlugin-protected.jar"
  overwrite: false

profile:
  platform: "auto"      # auto|bukkit|spigot|paper|folia|purpur|pufferfish|leaves|custom
  protection: "balanced" # balanced|strong|maximum

protection:
  renaming:
    enabled: true
    classes: true
    methods: true
    fields: true
    packages: true
  strings:
    enabled: true
    selective: true
    caching: true
    excludePackages: []
    excludeMethods: []
  constants:
    enabled: true
    integers: true
    excludePackages: []
    excludeMethods: []
  controlFlow:
    enabled: false
    light: true
  metadata:
    removeSourceFile: true
    removeLocalVariables: true
    removeLineNumbers: false
    preserveAnnotations: true
    preserveSignatures: true
  integrity:
    enabled: false
    manifest: true
    hash: true
    buildId: ""

compatibility:
  preserveMainClass: true
  preserveReflection: true
  preserveResources: true
  preservePublicApi: true
  preserveServiceLoader: true

dependencies:
  default: "preserve"
  include:
    - "com.azstudio.internal.**"
  exclude:
    - "org.bukkit.**"
    - "io.papermc.**"

signatures:
  mode: "remove" # remove|preserve

reporting:
  enabled: true
  mappingFile: "az-mappings.map"
  reportFile: "az-report.json"
```

## Notes

- `profile.platform` selects a Minecraft compatibility profile. `auto` uses detected platform.
- `profile.protection` applies presets to real knobs (`maximum` does not force control-flow on).
- Mapping and report files are written outside the output JAR.
- Signed JARs are sanitized by default (`signatures.mode: remove`).
