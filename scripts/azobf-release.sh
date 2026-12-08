#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AZOBF_HOME="${AZOBF_HOME:-$(cd "$SCRIPT_DIR/.." && pwd)}"

INPUT=""
OUTPUT=""
PROFILE="auto"
LEVEL="strong"
HEAP="2g"
CONFIG=""
INCLUDES=()
EXTRA_EXCLUDES=()
CLASSPATHS=()
REPORT_DIR=""
AUTO_CP=1
SHRINK=1
KEEP_NATIVES=""

usage() {
  cat <<'EOF'
Usage: azobf-release.sh --input <plugin.jar> [options]

Options:
  -i, --input <jar>         Input plugin JAR (required)
  -o, --output <jar>        Output JAR path (default: Minecraft-Plugins/jars/obfuscated/<name>.jar)
  --profile <platform>      Platform profile: auto, paper, folia, bukkit, spigot, purpur (default: auto)
  --level <level>           Protection level: balanced, strong, maximum (default: strong)
  --include <pattern>       Package glob to include (repeatable; auto-detected from plugin.yml if omitted)
  --exclude <pattern>       Extra package glob to exclude (repeatable)
  --cp <jar>                Classpath JAR for frame verification (repeatable; auto-detects paper-api if omitted)
  --no-auto-cp              Disable automatic paper-api discovery in ~/.gradle/caches
  --config <file>           Use a custom azobfuscator.yml instead of generating one
  --report-dir <dir>        Directory for .map and -report.json (default: <output-dir>/azobfuscator-reports)
  --no-shrink               Disable JAR shrinking (enabled by default)
  --keep-natives <list>     Comma-separated native platforms to keep (e.g. Linux/x86_64,Windows/x86_64)
  --heap <size>             JVM max heap for protect (default: 2g)
  -h, --help                Show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    -i|--input) INPUT="$2"; shift 2 ;;
    -o|--output) OUTPUT="$2"; shift 2 ;;
    --profile) PROFILE="$2"; shift 2 ;;
    --level) LEVEL="$2"; shift 2 ;;
    --include) INCLUDES+=("$2"); shift 2 ;;
    --exclude) EXTRA_EXCLUDES+=("$2"); shift 2 ;;
    --cp) CLASSPATHS+=("$2"); shift 2 ;;
    --no-auto-cp) AUTO_CP=0; shift ;;
    --config) CONFIG="$2"; shift 2 ;;
    --report-dir) REPORT_DIR="$2"; shift 2 ;;
    --no-shrink) SHRINK=0; shift ;;
    --keep-natives) KEEP_NATIVES="$2"; shift 2 ;;
    --heap) HEAP="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage >&2; exit 2 ;;
  esac
done

if [[ -z "$INPUT" ]]; then
  echo "Error: --input is required." >&2
  usage >&2
  exit 2
fi

if [[ ! -f "$INPUT" ]]; then
  echo "Error: input JAR not found: $INPUT" >&2
  exit 1
fi

INPUT="$(cd "$(dirname "$INPUT")" && pwd)/$(basename "$INPUT")"
BASE_NAME="$(basename "$INPUT" .jar)"

CENTRAL_JARS_DIR="${AZOBF_JARS_DIR:-/home/eren/Desktop/work/Minecraft-Plugins/jars}"
if [[ -z "$OUTPUT" ]]; then
  if [[ -d "$CENTRAL_JARS_DIR/obfuscated" ]]; then
    OUTPUT="$CENTRAL_JARS_DIR/obfuscated/${BASE_NAME}.jar"
  else
    OUTPUT="$(dirname "$INPUT")/obf/${BASE_NAME}.jar"
  fi
fi
mkdir -p "$(dirname "$OUTPUT")"
OUTPUT="$(cd "$(dirname "$OUTPUT")" && pwd)/$(basename "$OUTPUT")"

if [[ -z "$REPORT_DIR" ]]; then
  REPORT_DIR="$(dirname "$OUTPUT")/azobfuscator-reports"
fi
mkdir -p "$REPORT_DIR"

find_azobf_jar() {
  if [[ -n "${AZOBF_JAR:-}" && -f "$AZOBF_JAR" ]]; then
    echo "$AZOBF_JAR"
    return
  fi
  local found
  found="$(find "$AZOBF_HOME/dist" -maxdepth 1 -type f -name '*-all.jar' 2>/dev/null | head -n 1 || true)"
  if [[ -n "$found" ]]; then
    echo "$found"
    return
  fi
  if [[ -f "$AZOBF_HOME/app/build/libs/app-0.1.0-SNAPSHOT-all.jar" ]]; then
    echo "$AZOBF_HOME/app/build/libs/app-0.1.0-SNAPSHOT-all.jar"
    return
  fi
  echo "[azobf-release] Fat JAR missing, building :app:dist..." >&2
  (cd "$AZOBF_HOME" && ./gradlew :app:dist --no-daemon >&2)
  find "$AZOBF_HOME/dist" -maxdepth 1 -type f -name '*-all.jar' | head -n 1
}

AZOBF_FAT_JAR="$(find_azobf_jar)"
if [[ -z "$AZOBF_FAT_JAR" || ! -f "$AZOBF_FAT_JAR" ]]; then
  echo "Error: could not locate or build AzObfuscator fat JAR." >&2
  exit 1
fi

if [[ ${#CLASSPATHS[@]} -eq 0 && "$AUTO_CP" -eq 1 ]]; then
  PAPER_API="$(find "$HOME/.gradle/caches/modules-2/files-2.1/io.papermc.paper/paper-api" -type f -name 'paper-api-*.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar' 2>/dev/null | sort -V | tail -n 1 || true)"
  if [[ -n "$PAPER_API" ]]; then
    CLASSPATHS+=("$PAPER_API")
  fi
fi

if [[ ${#INCLUDES[@]} -eq 0 && -z "$CONFIG" ]]; then
  MAIN_CLASS=""
  for meta in paper-plugin.yml plugin.yml; do
    if unzip -p "$INPUT" "$meta" >/dev/null 2>&1; then
      MAIN_CLASS="$(unzip -p "$INPUT" "$meta" | awk -F':' '/^[[:space:]]*main[[:space:]]*:/ {gsub(/^[[:space:]]+|[[:space:]]+$|["'\'']/, "", $2); print $2; exit}')"
      [[ -n "$MAIN_CLASS" ]] && break
    fi
  done
  if [[ -n "$MAIN_CLASS" ]]; then
    IFS='.' read -r -a PARTS <<< "$MAIN_CLASS"
    if [[ ${#PARTS[@]} -ge 4 ]]; then
      INCLUDES+=("${PARTS[0]}.${PARTS[1]}.${PARTS[2]}.**")
    elif [[ ${#PARTS[@]} -ge 2 ]]; then
      PKG="${MAIN_CLASS%.*}"
      INCLUDES+=("${PKG}.**")
    fi
  fi
fi

MAP_FILE="$REPORT_DIR/${BASE_NAME}.map"
REPORT_FILE="$REPORT_DIR/${BASE_NAME}-report.json"

TMP_CFG=""
cleanup() {
  if [[ -n "$TMP_CFG" && -f "$TMP_CFG" ]]; then
    rm -f "$TMP_CFG"
  fi
}
trap cleanup EXIT

if [[ -z "$CONFIG" ]]; then
  TMP_CFG="$(mktemp /tmp/azobf-XXXXXX.yml)"
  {
    echo "profile:"
    echo "  platform: ${PROFILE}"
    echo "  protection: ${LEVEL}"
    echo "dependencies:"
    echo "  default: preserve"
    if [[ ${#INCLUDES[@]} -gt 0 ]]; then
      echo "  include:"
      for inc in "${INCLUDES[@]}"; do
        echo "    - \"${inc}\""
      done
    fi
    echo "  exclude:"
    for exc in \
      "org.bukkit.**" \
      "io.papermc.**" \
      "net.kyori.**" \
      "**.libs.**" \
      "org.bouncycastle.**" \
      "com.mysql.**" \
      "com.google.**" \
      "org.sqlite.**" \
      "org.xerial.**" \
      "org.slf4j.**" \
      "com.zaxxer.**" \
      "org.apache.**" \
      "io.netty.**" \
      "com.github.retrooper.**" \
      "org.geysermc.**"
    do
      echo "    - \"${exc}\""
    done
    for exc in "${EXTRA_EXCLUDES[@]}"; do
      echo "    - \"${exc}\""
    done
    echo "output:"
    echo "  overwrite: true"
    echo "reporting:"
    echo "  enabled: true"
    echo "  mapping-file: \"${MAP_FILE}\""
    echo "  report-file: \"${REPORT_FILE}\""
  } > "$TMP_CFG"
  CONFIG="$TMP_CFG"
fi

ARGS=(
  "protect"
  "--overwrite"
  "--config=${CONFIG}"
  "--profile=${PROFILE}"
  "--level=${LEVEL}"
  "-o=${OUTPUT}"
)
if [[ "$SHRINK" -eq 1 ]]; then
  ARGS+=("--shrink")
fi
if [[ -n "$KEEP_NATIVES" ]]; then
  ARGS+=("--keep-natives=${KEEP_NATIVES}")
fi
for cp in "${CLASSPATHS[@]}"; do
  ARGS+=("-cp=${cp}")
done
ARGS+=("$INPUT")

echo "[azobf-release] Protecting: $INPUT"
echo "[azobf-release] Output    : $OUTPUT"
echo "[azobf-release] Profile   : $PROFILE / $LEVEL"
if [[ ${#INCLUDES[@]} -gt 0 ]]; then
  echo "[azobf-release] Include   : ${INCLUDES[*]}"
fi
if [[ ${#CLASSPATHS[@]} -gt 0 ]]; then
  echo "[azobf-release] Classpath : ${CLASSPATHS[*]}"
fi

java "-Xmx${HEAP}" -jar "$AZOBF_FAT_JAR" "${ARGS[@]}"
java -Xmx1g -jar "$AZOBF_FAT_JAR" verify "$OUTPUT"

if [[ -d "$CENTRAL_JARS_DIR/unobfuscated" && "$INPUT" != "$CENTRAL_JARS_DIR/unobfuscated/${BASE_NAME}.jar" ]]; then
  cp "$INPUT" "$CENTRAL_JARS_DIR/unobfuscated/${BASE_NAME}.jar"
fi
if [[ -d "$CENTRAL_JARS_DIR/obfuscated" && "$OUTPUT" != "$CENTRAL_JARS_DIR/obfuscated/${BASE_NAME}.jar" ]]; then
  cp "$OUTPUT" "$CENTRAL_JARS_DIR/obfuscated/${BASE_NAME}.jar"
fi

SHA="$(sha256sum "$OUTPUT" | awk '{print $1}')"
SIZE="$(du -h "$OUTPUT" | awk '{print $1}')"
echo ""
echo "[azobf-release] DONE"
echo "  Output  : $OUTPUT ($SIZE)"
echo "  SHA-256 : $SHA"
echo "  Mappings: $MAP_FILE"
echo "  Report  : $REPORT_FILE"
