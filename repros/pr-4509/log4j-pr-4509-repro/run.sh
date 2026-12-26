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
DISRUPTOR="$R/com/lmax/disruptor/3.4.4/disruptor-3.4.4.jar"
[ -s "$DISRUPTOR" ] || mvn -q dependency:resolve >/dev/null
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api and log4j-core jars for $V" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT" "$HERE/target"
CLASSES="$HERE/target/classes-$L"; mkdir -p "$CLASSES/META-INF/services"
javac --release 11 -nowarn -d "$CLASSES" -cp "$API:$CORE" src/main/java/*.java
cp src/main/resources/*.xml "$CLASSES/"
cp src/main/resources/META-INF/services/* "$CLASSES/META-INF/services/"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
CP="$API:$CORE:$CLASSES"
GF="-Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j2.enable.threadlocals=true"
J="java -Xmx256m -Dout.file=$WORK/out.log"
FORKS="${FORKS:-7}"
{
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "java: $(java -version 2>&1 | head -1)"
  for s in ${SCENARIOS:-unit provider provider-control sync-props async-props alloc}; do
    echo "== $s"
    case "$s" in
      unit)
        java -Xmx256m -cp "$API:$CLASSES" Unit "$HERE/target/ser" "$L" 2>&1 | head -c 30000 || true ;;
      provider)
        $J $GF -Dlog4j.configurationFile=log4j2-sync.xml -Dextra.entries=3 -cp "$CP" Workout provider 2>&1 | head -c 30000 || true ;;
      provider-control)
        $J -Dlog4j2.enable.threadlocals=true -Dlog4j.configurationFile=log4j2-sync.xml -Dextra.entries=3 -cp "$CP" Workout provider 2>&1 | head -c 30000 || true ;;
      sync-props)
        $J $GF -Dlog4j.configurationFile=log4j2-props.xml -Dextra.entries=0 -cp "$CP" Workout sync-props 2>&1 | head -c 30000 || true ;;
      async-props)
        $J $GF -Dlog4j.configurationFile=log4j2-props.xml -Dextra.entries=0 \
          -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector \
          -Dlog4j2.asyncLoggerRingBufferSize=128 -cp "$CP:$DISRUPTOR" Workout async-props 2>&1 | head -c 30000 || true ;;
      alloc)
        for c in "tc-first 0" "tc-first 3" "empty-first 3"; do
          set -- $c
          for f in $(seq 1 "$FORKS"); do
            $J $GF -Dlog4j.configurationFile=log4j2-sync.xml -Dextra.entries="$2" -cp "$CP" Workout alloc "$1" 2>&1 | head -c 2000 || true
          done
        done ;;
    esac
  done
} 2>&1 | tee "$OUT/result.txt"
