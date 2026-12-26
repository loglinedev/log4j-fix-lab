#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version>   (RUNS, WARM_UP and EVENTS override the run settings)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
RUNS="${RUNS:-5}"; WARM_UP="${WARM_UP:-300000}"; EVENTS="${EVENTS:-1000000}"
rm -rf target
mvn -q -Dcore.version="$V" -Dapi.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1), $RUNS runs of $EVENTS events after $WARM_UP warm-up, standard output piped into wc -c"
  printf '  %-24s %14s %22s %12s %14s\n' config "events/ms med" "min..max" "B/event" "bytes on pipe"
  for C in console-default console-direct console-noflush console-direct-noflush file-dev-stdout; do
    : >"$OUT/$C.txt"
    for I in $(seq 1 "$RUNS"); do
      BYTES="$(java -Xmx512m $(cfg "$C.xml") -cp "$CP" probe.Stdout "$WARM_UP" "$EVENTS" 2> >(grep -m 20 -E '^RESULT|Exception|Error|ERROR' >>"$OUT/$C.txt") | wc -c | tr -d ' ')"
      echo "$BYTES" >>"$OUT/$C.bytes.txt"
      if [ "$BYTES" = 0 ]; then echo "  $C: nothing reached the pipe, see $OUT/$C.txt" ; break; fi
    done
    RATES="$(grep -o 'events_per_ms=[0-9]*' "$OUT/$C.txt" | cut -d= -f2 | sort -n)"
    N="$(echo "$RATES" | grep -c .)"
    MED="$(echo "$RATES" | sed -n "$(( (N + 1) / 2 ))p")"
    printf '  %-24s %14s %22s %12s %14s\n' "$C" "$MED" "$(echo "$RATES" | head -1)..$(echo "$RATES" | tail -1)" "$(grep -o 'bytes_per_event=[0-9]*' "$OUT/$C.txt" | cut -d= -f2 | sort -n | sed -n "$(( (N + 1) / 2 ))p")" "$(sort -n "$OUT/$C.bytes.txt" | tail -1)"
  done
  echo "lines on standard output for one error event with a two-level exception:"
  for C in console-pattern console-default; do
    printf '  %-24s %s\n' "$C" "$(java $(cfg "$C.xml") -cp "$CP" probe.Lines 2>/dev/null | wc -l | tr -d ' ')"
  done
} | tee "$OUT/result.txt"
rm -rf target
exit 0
