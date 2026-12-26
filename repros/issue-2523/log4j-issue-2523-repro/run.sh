#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api and log4j-core jars> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
R="$HOME/.m2/repository"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
  CORE=$(ls "$J"/log4j-core-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1)
else
  L="${2:-$V}"
  API="$R/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar"; CORE="$R/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar"
  if [ ! -s "$API" ] || [ ! -s "$CORE" ]; then
    mvn -q -Dlog4j.version="$V" dependency:resolve >/dev/null
  fi
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api and log4j-core jars for $V" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT" "$HERE/target"
CLASSES="$HERE/target/classes-$L"; WEBAPP="$HERE/target/webapp-$L"; DRIVER="$HERE/target/classes-driver"
mkdir -p "$CLASSES" "$WEBAPP" "$DRIVER"
javac --release 11 -nowarn -d "$CLASSES" -cp "$API:$CORE" src/main/java/*.java src/driver/java/Peek.java
javac --release 11 -nowarn -d "$WEBAPP" -cp "$API" src/webapp/java/*.java
javac --release 11 -nowarn -d "$DRIVER" src/driver/java/*.java
cp src/main/resources/*.xml "$CLASSES/"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
CP="$API:$CORE:$CLASSES"
OPEN="--add-opens java.base/java.lang=ALL-UNNAMED"
COW="-Dlog4j2.threadContextMap=org.apache.logging.log4j.spi.CopyOnWriteSortedArrayThreadContextMap"
DEF="-Dlog4j2.threadContextMap=org.apache.logging.log4j.spi.DefaultThreadContextMap"
J="java -Xmx256m -XX:+UseSerialGC -Dlog4j.configurationFile=log4j2-issue.xml"
{
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "== reporter's steps, the map this version picks by default"
  $J $OPEN -Dout.file="$WORK/a.log" -cp "$CP" Repro 2>&1 | head -c 6000 || true
  echo "== reporter's steps, DefaultThreadContextMap asked for by name"
  $J $OPEN $DEF -Dout.file="$WORK/b.log" -cp "$CP" Repro 2>&1 | head -c 6000 || true
  echo "== reporter's steps, CopyOnWriteSortedArrayThreadContextMap asked for by name"
  $J $OPEN $COW -Dout.file="$WORK/c.log" -cp "$CP" Repro 2>&1 | head -c 6000 || true
  echo "== minimal: DefaultThreadContextMap alone, log4j-api only"
  java -Xmx256m $OPEN -cp "$API:$CLASSES" Minimal 2>&1 | head -c 6000 || true
  echo "== web application: log4j-api, log4j-core and the app class in a child URLClassLoader, the pooled thread outlives it (3 JVMs per mode)"
  for m in none pin-control reporter; do
    for f in 1 2 3; do
      java -Xmx128m -XX:+UseSerialGC $OPEN -cp "$DRIVER" Driver "$m" "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
    done
  done
  echo "== web application, DefaultThreadContextMap asked for by name"
  for f in 1 2 3; do
    java -Xmx128m -XX:+UseSerialGC $OPEN $DEF -cp "$DRIVER" Driver reporter "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
  done
  echo "== web application, CopyOnWriteSortedArrayThreadContextMap asked for by name"
  for f in 1 2 3; do
    java -Xmx128m -XX:+UseSerialGC $OPEN $COW -cp "$DRIVER" Driver reporter "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
  done
} 2>&1 | tee "$OUT/result.txt"
