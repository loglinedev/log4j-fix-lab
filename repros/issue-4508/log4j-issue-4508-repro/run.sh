#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api and log4j-core jars> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  CORE=$(ls "$J"/log4j-core-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
else
  L="${2:-$V}"
  R="$HOME/.m2/repository/org/apache/logging/log4j"
  API="$R/log4j-api/$V/log4j-api-$V.jar"; CORE="$R/log4j-core/$V/log4j-core-$V.jar"
  if [ ! -s "$API" ] || [ ! -s "$CORE" ]; then
    mvn -q -Dlog4j.version="$V" dependency:resolve >/dev/null
  fi
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api and log4j-core jars for $V" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
mkdir -p "$WORK/META-INF/services"
cp src/main/java/Repro.java src/main/java/Minimal.java "$WORK/"
cp src/main/resources/META-INF/services/* "$WORK/META-INF/services/"
{
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "java: $(java -version 2>&1 | head -1)"
  cd "$WORK"
  echo "== R1 reporter's steps: javac, then java with the three properties, repro classes after log4j-core"
  javac -cp "$API:$CORE" Repro.java
  java -Xmx128m -Dlog4j2.status.LoggerLevel=WARN -Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true \
    -cp "$API:$CORE:." Repro 2>&1 | head -c 20000 || true
  echo "== R2 reporter's control: the same without the garbage-free thread context map"
  java -Xmx128m -Dlog4j2.status.LoggerLevel=WARN -Dlog4j2.enable.threadlocals=true \
    -cp "$API:$CORE:." Repro 2>&1 | head -c 20000 || true
  echo "== R3 the same as R1, repro classes before log4j-core (ExtraProvider runs first)"
  java -Xmx128m -Dlog4j2.status.LoggerLevel=WARN -Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true \
    -cp ".:$API:$CORE" Repro 2>&1 | head -c 20000 || true
  echo "== M1 minimal: SortedArrayStringMap alone, log4j-api only"
  javac -cp "$API" Minimal.java
  java -Xmx128m -cp "$API:." Minimal 2>&1 | head -c 20000 || true
} 2>&1 | tee "$OUT/result.txt"
