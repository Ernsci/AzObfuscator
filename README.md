# AzObfuscator

**AzObfuscator** is an advanced Java bytecode protection engine developed by **AzStudio**.

- Target: Minecraft Java plugins
- Interface: CLI
- Runtime: Java 21+
- Build: Gradle (Kotlin DSL), ASM

## Features (implemented)

- JAR analysis/verification (safe archive handling, manifest/signature handling, ASM bytecode parsing).
- Minecraft platform profiles: `auto`, `bukkit`, `spigot`, `paper`, `folia`, `purpur`, `pufferfish`, `leaves`, `custom`.
- Central mapping registry + symbol renaming (classes/methods/fields/packages) with conservative safety rules.
- String protection (LDC string constants) and integer/long constant protection.
- Optional metadata cleanup (source/local vars/line numbers).
- Optional light control-flow obfuscation (disabled by default).
- Mapping export (`.map`) and JSON protection report outside the output JAR.
- Optional integrity manifest (SHA-256 hashes) outside the output JAR.

## Build

```bash
./gradlew build
```

Standalone executable JAR:

```bash
./gradlew :app:fatJar
# output: app/build/libs/app-0.1.0-SNAPSHOT-all.jar
```

## CLI

```bash
java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar --help
java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar --version

java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar analyze input.jar
java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar protect input.jar -o output-protected.jar --profile paper --level balanced
java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar verify output-protected.jar
java -jar app/build/libs/app-0.1.0-SNAPSHOT-all.jar report output-protected.jar -o report.json
```

## Configuration

See:
- `azobfuscator.yml` (example)
- `docs/configuration.md`
- `docs/compatibility.md`
- `docs/transformations.md`

## Safety / limits

- Correctness and compatibility are prioritized over aggressive obfuscation.
- Unknown/sensitive symbols default to preservation.
- Signed JARs are sanitized by default when rebuilt (`signatures.mode: remove`).
- String protection currently covers LDC string constants; Java 9+ `StringConcatFactory` bootstrap recipe strings are not rewritten by this pass.
- Full Minecraft server runtime compatibility should be validated on real target servers.

## Status

Phases 1-8 implemented in this repository. Not marked as 1.0.0 release until all release requirements are fully validated.
