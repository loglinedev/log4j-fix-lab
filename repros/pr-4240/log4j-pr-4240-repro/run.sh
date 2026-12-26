#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <2.x or 3.x release> [label] | run.sh <dir with log4j-core, log4j-kit and log4j-plugins 3.x jars> <label>}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
HERE="$PWD"
R="$HOME/.m2/repository/org/apache/logging/log4j"
API_FOR_MAIN=2.26.1
mkdir -p "$HERE/target"
if [ -d "$ARG" ]; then
  J="$(cd "$ARG" && pwd)"
  ls "$J"/log4j-core-3*.jar "$J"/log4j-kit-3*.jar "$J"/log4j-plugins-3*.jar >/dev/null 2>&1 || { echo "jar directory $J has no log4j-core, log4j-kit and log4j-plugins 3.x jar; rebuild it as the README says" >&2; exit 2; }
  [ -s "$R/log4j-api/$API_FOR_MAIN/log4j-api-$API_FOR_MAIN.jar" ] || mvn -q -Dlog4j.version="$API_FOR_MAIN" dependency:resolve >/dev/null
  CP="$R/log4j-api/$API_FOR_MAIN/log4j-api-$API_FOR_MAIN.jar:$(ls "$J"/log4j-core-3*.jar | head -1):$(ls "$J"/log4j-kit-3*.jar | head -1):$(ls "$J"/log4j-plugins-3*.jar | head -1)"
elif [[ "$ARG" == 3.* ]]; then
  mvn -q -f pom-3x.xml -Dlog4j.version="$ARG" dependency:build-classpath -Dmdep.outputFile="$HERE/target/cp-$ARG.txt" >/dev/null
  CP="$(cat "$HERE/target/cp-$ARG.txt")"
else
  mvn -q -Dlog4j.version="$ARG" dependency:build-classpath -Dmdep.outputFile="$HERE/target/cp-$ARG.txt" >/dev/null
  CP="$(cat "$HERE/target/cp-$ARG.txt")"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/resources/log4j2.xml "$WORK/repro-config.xml"
{
  echo "label=$L"
  echo "jars: $(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo "java: $(java -version 2>&1 | head -1)"
  javac -proc:none -cp "$CP" -d "$WORK" src/main/java/Repro.java
  perl -e 'alarm 60; exec @ARGV' java -Xmx128m \
    -Dlog4j2.configurationFile="$WORK/repro-config.xml" -Dlog4j.configuration.location="$WORK/repro-config.xml" \
    -cp "$CP:$WORK" Repro 2>&1 | head -c 20000 | sed "s|$WORK|<work>|g" || true
} 2>&1 | tee "$OUT/result.txt"
