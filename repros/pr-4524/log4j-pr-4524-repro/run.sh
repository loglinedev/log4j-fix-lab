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
INH="-Dlog4j2.isThreadContextMapInheritable=true"
GF="-Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true"
J="java -Xmx256m -XX:+UseSerialGC -Dlog4j.configurationFile=log4j2-pool.xml"
FORKS="${FORKS:-7}"
LOADER_RUNS="${LOADER_RUNS:-3}"
{
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "java: $(java -version 2>&1 | head -1)"
  for s in ${SCENARIOS:-behave pool classloader alloc}; do
    case "$s" in
      behave)
        echo "== behave (plain ThreadLocal)"
        java -Xmx256m -cp "$CP" Behave 2>&1 | head -c 30000 || true
        echo "== behave (InheritableThreadLocal)"
        java -Xmx256m $INH -cp "$CP" Behave 2>&1 | head -c 30000 || true ;;
      pool)
        echo "== pool (default map, plain ThreadLocal)"
        $J $OPEN -Dout.file="$WORK/pool.log" -cp "$CP" Pool 2>&1 | head -c 30000 || true
        echo "== pool (default map, InheritableThreadLocal)"
        $J $OPEN $INH -Dout.file="$WORK/pool-inh.log" -cp "$CP" Pool 2>&1 | head -c 30000 || true
        echo "== pool (garbage-free map)"
        $J $OPEN $GF -Dout.file="$WORK/pool-gf.log" -cp "$CP" Pool 2>&1 | head -c 30000 || true ;;
      classloader)
        echo "== classloader (log4j-api, log4j-core and the app class in a child URLClassLoader, pool thread outlives it; $LOADER_RUNS JVMs per mode)"
        for m in none pin-control map-untouched map-put-only map-put-remove map-put-remove-read map-put-removeAll map-put-clear map-putAll-empty closeable-map stack-peek-only stack-push-pop stack-push-clear stack-push-trim closeable-stack; do
          for f in $(seq 1 "$LOADER_RUNS"); do
            java -Xmx128m -XX:+UseSerialGC $OPEN -cp "$DRIVER" Driver "$m" "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
          done
        done
        echo "== classloader, InheritableThreadLocal"
        for m in map-put-only map-put-remove map-put-remove-read map-put-removeAll map-put-clear; do
          for f in $(seq 1 "$LOADER_RUNS"); do
            java -Xmx128m -XX:+UseSerialGC $OPEN $INH -cp "$DRIVER" Driver "$m" "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
          done
        done ;;
      classloader-webapp)
        echo "== classloader, -Dlog4j2.isWebapp=true ($LOADER_RUNS JVMs per mode)"
        for m in none pin-control map-put-remove map-put-removeAll stack-push-pop stack-push-trim closeable-stack stack-push-clear; do
          for f in $(seq 1 "$LOADER_RUNS"); do
            java -Xmx128m -XX:+UseSerialGC $OPEN -Dlog4j2.isWebapp=true -cp "$DRIVER" Driver "$m" "$API:$CORE" "$WEBAPP" 2>&1 | head -c 3000 || true
          done
        done ;;
      alloc)
        echo "== alloc ($FORKS JVMs per mode, ThreadMXBean.getThreadAllocatedBytes on the calling thread)"
        for m in ${ALLOC_MODES:-put-remove put-log-remove put-log-remove-log put2-log-removeAll closeable-log put-log-clear outer-put-log-remove}; do
          for f in $(seq 1 "$FORKS"); do
            $J -Dout.file="$WORK/alloc.log" -cp "$CP" Alloc "$m" 2>&1 | head -c 2000 || true
          done
        done
        echo "== alloc, InheritableThreadLocal"
        for m in put-remove put-log-remove; do
          for f in $(seq 1 "$FORKS"); do
            $J $INH -Dout.file="$WORK/alloc.log" -cp "$CP" Alloc "$m" 2>&1 | head -c 2000 || true
          done
        done ;;
    esac
  done
} 2>&1 | tee "$OUT/result.txt"
