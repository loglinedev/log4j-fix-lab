#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]   (JAVA21_HOME required or found by java_home; JAVA25_HOME optional)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-$V}"
THREADS="${THREADS:-100000}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
J21="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
rm -rf target
JAVA_HOME="$J21" mvn -q -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
cfg() { echo "-Dout=$OUT -Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
held() { "$J21/bin/java" -Xmx4g $2 $(cfg file.xml) -cp "$CP" VT "$THREADS" 1 hold $3 2>&1 | grep -E 'HEAP|Exception|ERROR' | sed "s/^/$1: /"; }
{
  echo "log4j-core $V, $("$J21/bin/java" -version 2>&1 | head -1), $THREADS virtual threads, each logs once and stays alive"
  held "no logging (baseline)" "" nolog
  for i in 1 2; do held "default, run $i" "" ""; done
  if [[ "$V" == 3.* ]]; then
    for i in 1 2; do held "-Dlog4j.recycler.factory=queue, run $i" "-Dlog4j.recycler.factory=queue" ""; done
  else
    for i in 1 2; do held "-Dlog4j2.enableThreadlocals=false, run $i" "-Dlog4j2.enableThreadlocals=false" ""; done
  fi
  if [[ -n "${JAVA25_HOME:-}" ]]; then
    mkdir -p target/classes25
    "$JAVA25_HOME/bin/javac" --release 25 --enable-preview -cp "$CP" -d target/classes25 src25/*.java 2>>"$OUT/build.txt"
    cp -R src25/META-INF target/classes25/
    echo "structured concurrency, $("$JAVA25_HOME/bin/java" -version 2>&1 | head -1):"
    "$JAVA25_HOME/bin/java" --enable-preview $(cfg console.xml) -cp "target/classes25:$CP" Scoped 2>&1 | grep -v '^WARNING'
    echo "ScopedContext class in log4j-api or core: $(for j in $(echo "$CP" | tr ':' '\n' | grep log4j); do unzip -l "$j"; done | grep -c 'ScopedContext')"
  else
    echo "structured concurrency: skipped, JAVA25_HOME not set"
  fi
} | tee "$OUT/result.txt"
exit 0
