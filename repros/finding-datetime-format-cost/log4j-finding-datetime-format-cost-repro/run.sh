#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version>}"
EVENTS="${EVENTS:-2000000}"
FORKS="${FORKS:-7}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
J="${JAVA17_HOME:-$(/usr/libexec/java_home -v 17)}"
rm -rf target
JAVA_HOME="$J" mvn -q -Dcore.version="$V" -Dapi.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
{
  echo "log4j $V, $("$J/bin/java" -version 2>&1 | head -1), $EVENTS events, $FORKS forks, one thread, File appender on /dev/null"
  for c in none default iso8601 custom micros zone text; do
    b=""; n=""
    for i in $(seq 1 "$FORKS"); do
      r=$("$J/bin/java" -Xmx1g -Dlog4j2.configurationFile=cfg/$c.xml -cp "$CP" probe.Main "$EVENTS" 2>&1 | grep B_PER_EVENT | head -1)
      b="$b $(echo "$r" | awk '{print $2}')"; n="$n $(echo "$r" | awk '{print $4}')"
    done
    echo "$c | B/event: $(echo $b | tr ' ' '\n' | sort -n | sed -n '1p;$p' | tr '\n' ' ') | ns/event: $(echo $n | tr ' ' '\n' | sort -n | sed -n '1p;$p' | tr '\n' ' ')"
  done
} | tee "$OUT/result.txt"
