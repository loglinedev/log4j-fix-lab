#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [JAR_DIR=dir] [COMPAT=true] run.sh <2.x.y release | label for the three jars in JAR_DIR>}"
cd "$(dirname "$0")"
HERE="$PWD"
COMPAT="${COMPAT:-false}"
LABEL="$VERSION-compat-$COMPAT"
OUT="$HERE/../output/$LABEL"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
mkdir -p "$HERE/target/classes/$LABEL" "$OUT"
if [ -n "${JAR_DIR:-}" ]; then
  COUNT=$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | wc -l | tr -d ' ')
  [ "$COUNT" = "3" ] || { echo "JAR_DIR must hold exactly log4j-api, log4j-core and log4j-1.2-api jars, found $COUNT" >&2; exit 2; }
  CP="$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | sort | tr '\n' ':')"
else
  CP=""
  for A in log4j-api log4j-core log4j-1.2-api; do
    [ -f "$M2/$A/$VERSION/$A-$VERSION.jar" ] || { echo "release jar missing: $A $VERSION" >&2; exit 2; }
    CP="$CP$M2/$A/$VERSION/$A-$VERSION.jar:"
  done
fi
javac --release 8 -nowarn -proc:none -cp "$CP" -d "$HERE/target/classes/$LABEL" "$HERE"/src/main/java/repro/*.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }
: > "$OUT/results.txt"
for SCENARIO in ${SCENARIOS:-issue-3667 first-touch-config set-level add-appender set-additivity reset-configuration shutdown category-shutdown repository-shutdown basic-reset-configuration basic-configure}; do
  CONFIG=(-Dlog4j2.configurationFile="$HERE/src/main/resources/repro-log4j2.xml")
  if [ "$SCENARIO" = "issue-3667" ] || [ "$SCENARIO" = "issue-3667-configurator" ]; then
    CONFIG=()
  fi
  perl -e 'alarm 60; exec @ARGV' java -Dlog4j1.compatibility="$COMPAT" ${CONFIG[@]+"${CONFIG[@]}"} \
    -cp "$HERE/target/classes/$LABEL:$CP" repro.Repro "$SCENARIO" 2>&1 | head -c 20000 | cut -c1-400 > "$OUT/$SCENARIO.log" || true
  grep -oh 'RESULT .*' "$OUT/$SCENARIO.log" | tee -a "$OUT/results.txt" || echo "RESULT $SCENARIO | no result line" | tee -a "$OUT/results.txt"
done
