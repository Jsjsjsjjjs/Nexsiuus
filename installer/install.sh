#!/usr/bin/env bash
set -Eeuo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
MODE="install"
[[ "${1:-}" == "--check" ]] && MODE=check
[[ "${1:-}" == "--dry-run" ]] && MODE=dry-run

fail(){ echo "[NEXUS] ERROR: $*" >&2; exit 1; }
command -v java >/dev/null || fail "Java is not installed. Install Java 21."
command -v mvn >/dev/null || fail "Maven is not installed. Install Maven 3.9+."
command -v python3 >/dev/null || fail "Python 3 is not installed."
JAVA_VER="$(java -version 2>&1 | awk -F '[\".]' '/version/ {print $2; exit}')"
[[ -n "$JAVA_VER" && "$JAVA_VER" -ge 21 ]] || fail "Java 21+ required; detected ${JAVA_VER:-unknown}."

echo "[NEXUS] Validating single-server map manifest and configuration..."
python3 "$ROOT/maps/tools/validate_manifest.py" || fail "Map manifest validation failed."
python3 "$ROOT/scripts/validate_single_server.py" || fail "Single-server validation failed."
if [[ "$MODE" == check ]]; then echo "[NEXUS] Single-server environment checks passed."; exit 0; fi
if [[ "$MODE" == dry-run ]]; then echo "[NEXUS] Dry run: would run the default Paper-only Maven reactor and stage deploy/single-server/."; exit 0; fi

cd "$ROOT"
echo "[NEXUS] Building single-server Paper plugins (proxy excluded)..."
mvn clean verify
OUT="$ROOT/deploy/single-server"
mkdir -p "$OUT/plugins" "$OUT/maps" "$OUT/configs"
for module in lobby practice bedwars minigames aim-trainer ffa parkour map-importer; do
  jar="$(find "$ROOT/$module/target" -maxdepth 1 -type f -name '*.jar' ! -name '*sources*' ! -name '*javadoc*' | sort | head -n1 || true)"
  [[ -n "$jar" ]] || fail "No built plugin JAR found for $module"
  cp "$jar" "$OUT/plugins/"
done
cp -R "$ROOT/maps/." "$OUT/maps/"
cp -R "$ROOT/single-server/configs/." "$OUT/configs/"
cp "$ROOT/single-server/README.md" "$ROOT/single-server/NEXUS_LOBBY_MAP.md" "$OUT/"
printf 'Edition: single Paper server\nJava: 21\n' > "$OUT/BUILD-INFO.txt"
echo "[NEXUS] Single-server bundle staged at deploy/single-server/."
echo "[NEXUS] No proxy, remote backend processes, or fleet manager is required."
echo "[NEXUS] World/map imports and host-side plugin uploads still require provider-supported access."
