#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [JAR_DIR=dir] [COMPAT=false] run.sh <1.2.17 | 2.x.y release | label for the three jars in JAR_DIR>}"
cd "$(dirname "$0")"
HERE="$PWD"
COMPAT="${COMPAT:-true}"
LABEL="$VERSION"
if [ "$VERSION" != "1.2.17" ] && [ "$COMPAT" != "true" ]; then
  LABEL="$VERSION-no-compat"
fi
OUT="$HERE/../output/$LABEL"
LIB="$HERE/target/lib"
M2="$HOME/.m2/repository"
CENTRAL="https://repo1.maven.org/maven2"
mkdir -p "$LIB" "$HERE/target/classes" "$OUT"

fetch() {
  local path="$1" name
  name="$(basename "$path")"
  if [ -f "$M2/$path" ]; then
    echo "$M2/$path"
    return
  fi
  if [ ! -s "$LIB/$name" ]; then
    curl -sSfL --max-time 60 -o "$LIB/$name" "$CENTRAL/$path"
  fi
  echo "$LIB/$name"
}

LOG4J1="$(fetch log4j/log4j/1.2.17/log4j-1.2.17.jar)"
javac --release 8 -nowarn -cp "$LOG4J1" -d "$HERE/target/classes" "$HERE"/src/main/java/repro/*.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }

JVM_ARGS=()
if [ "$VERSION" = "1.2.17" ]; then
  CP="$LOG4J1"
elif [ -n "${JAR_DIR:-}" ]; then
  COUNT=$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | wc -l | tr -d ' ')
  [ "$COUNT" = "3" ] || { echo "JAR_DIR must hold exactly log4j-api, log4j-core and log4j-1.2-api jars, found $COUNT" >&2; exit 2; }
  CP="$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | sort | tr '\n' ':')"
  JVM_ARGS=(-Dlog4j1.compatibility="$COMPAT")
else
  CP=""
  for A in log4j-api log4j-core log4j-1.2-api; do
    CP="$CP$(fetch org/apache/logging/log4j/$A/$VERSION/$A-$VERSION.jar):"
  done
  JVM_ARGS=(-Dlog4j1.compatibility="$COMPAT")
fi

WORK="$HERE/target/work/$LABEL"
if [ -d "$WORK" ]; then
  find "$WORK" -type f -delete
fi
mkdir -p "$WORK"
: > "$OUT/results.txt"
for SCENARIO in ${SCENARIOS:-reset-then-configure basic-reset-then-configure reset-key-in-properties reset-then-appender-in-code reset-only reset-twice-then-configure}; do
  perl -e 'alarm 60; exec @ARGV' java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$HERE/target/classes:$CP" repro.Repro "$SCENARIO" "$WORK" 2>&1 \
    | head -c 20000 | sed -e "s|$WORK|<work>|g" | cut -c1-400 > "$OUT/$SCENARIO.log" || true
  grep -h '^RESULT ' "$OUT/$SCENARIO.log" | tee -a "$OUT/results.txt" || echo "RESULT $SCENARIO | no result line" | tee -a "$OUT/results.txt"
done
