# Compatibility

AzObfuscator targets Minecraft Java plugins and uses conservative preservation rules.

## Supported profiles

- `auto`
- `bukkit`
- `spigot`
- `paper`
- `folia`
- `purpur`
- `pufferfish`
- `leaves`
- `custom`

## Detection

Platform detection is static (archive metadata/class references), not server runtime probing.

Signals include:
- `plugin.yml` / `paper-plugin.yml`
- `main:` entry point
- Folia marker (`folia-supported: true`) / threaded-region API references
- Paper/Spigot/Bukkit API references
- Purpur/Pufferfish/Leaves API references when present

If detection is ambiguous, analysis reports warnings and preservation stays conservative.

## Preservation defaults

For non-`custom` Minecraft profiles, compatibility preservation is forced on:
- main class
- reflection-sensitive symbols
- resources
- service loader entries

External server APIs (Bukkit/Paper/etc.) and unknown ownership should remain preserved.

## Limits

- Paper-fork detection (Purpur/Pufferfish/Leaves) depends on visible API references/metadata.
- Full runtime compatibility requires testing on real target servers; this repo includes JVM/fixture verification and profile detection tests.
