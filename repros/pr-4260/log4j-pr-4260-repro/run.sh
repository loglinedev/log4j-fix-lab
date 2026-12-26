#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | dir with log4j-api and log4j-core jars> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ -d "$ARG" ]; then
  J="$(cd "$ARG" && pwd)"
  API=$(ls "$J"/log4j-api-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
  CORE=$(ls "$J"/log4j-core-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
else
  R="$HOME/.m2/repository/org/apache/logging/log4j"
  API="$R/log4j-api/$ARG/log4j-api-$ARG.jar"; CORE="$R/log4j-core/$ARG/log4j-core-$ARG.jar"
  if [ ! -s "$API" ] || [ ! -s "$CORE" ]; then
    mvn -q -Dlog4j.version="$ARG" dependency:resolve >/dev/null
  fi
fi
[ -n "$API" ] && [ -s "$API" ] && [ -n "$CORE" ] && [ -s "$CORE" ] || { echo "no log4j-api and log4j-core jar for $ARG; rebuild the jar directory as the README says" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT" "$HERE/target"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
for pair in "log4j-api:$API" "log4j-core:$CORE"; do
  N="${pair%%:*}"; F="${pair#*:}"
  { echo "jar: $(basename "$F")  bytes: $(wc -c < "$F" | tr -d ' ')  entries: $(unzip -Z1 "$F" | wc -l | tr -d ' ')"
    echo "-- META-INF/versions entries (size name)"
    unzip -l "$F" | awk '$4 ~ /^META-INF\/versions\// && $4 !~ /\/$/ {print $1, $4}' | sort -k2 | head -60
  } > "$OUT/$N-versions.txt"
  { echo "-- jar --describe-module --file $(basename "$F")"
    jar --describe-module --file "$F" 2>&1 | sed "s|$(dirname "$F")/||" | sort | head -120
    echo "-- module-info.class entries"
    unzip -l "$F" | awk '$4 ~ /module-info\.class$/ {print $1, $4}' | head -5
  } > "$OUT/$N-module.txt"
  { unzip -p "$F" META-INF/MANIFEST.MF | tr -d '\r' | awk '/^[A-Za-z-]+:/ {h=$1} h ~ /^(Multi-Release|Automatic-Module-Name|Bundle-SymbolicName|Bundle-Version|Build-Jdk-Spec|Implementation-Version):/ {print}' | head -30
  } > "$OUT/$N-manifest.txt"
done
{
  echo "label=$L"
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "java: $(java -version 2>&1 | head -1)"
  for N in log4j-api log4j-core; do
    echo "== $N"
    head -1 "$OUT/$N-versions.txt"
    echo "versions/9 classes: $(grep -c '^[0-9]* META-INF/versions/9/.*\.class$' "$OUT/$N-versions.txt" || true)"
    grep -m1 '^Multi-Release' "$OUT/$N-manifest.txt" || echo "Multi-Release: (absent)"
    grep -m1 -E '^[a-z.0-9]+@|^org\.apache' "$OUT/$N-module.txt" || true
    tail -2 "$OUT/$N-module.txt"
  done
  javac -proc:none -cp "$API:$CORE" -d "$WORK" src/main/java/Repro.java
  echo "== class path: java -cp api:core:work Repro"
  perl -e 'alarm 60; exec @ARGV' java -Xmx128m -cp "$API:$CORE:$WORK" Repro 2>&1 | head -c 20000 || true
  echo "== module path: java -p api:core --add-modules org.apache.logging.log4j.core -cp work Repro"
  perl -e 'alarm 60; exec @ARGV' java -Xmx128m -p "$API:$CORE" --add-modules org.apache.logging.log4j.core -cp "$WORK" Repro 2>&1 | head -c 20000 || true
} 2>&1 | tee "$OUT/result.txt"
