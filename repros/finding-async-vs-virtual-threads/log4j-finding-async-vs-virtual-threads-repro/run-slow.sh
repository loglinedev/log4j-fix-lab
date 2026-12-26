#!/bin/bash
set -uo pipefail
V="${1:?usage: run-slow.sh <log4j core version> [label]   (FORKS, TOTAL, DELAY_MS, CONFIGS, CELLS, DISRUPTOR, PORT override the run settings)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-slow-$V}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
FORKS="${FORKS:-5}"
TOTAL="${TOTAL:-10000}"
DELAY_MS="${DELAY_MS:-1}"
CONFIGS="${CONFIGS:-http-sync http-async-queue http-async-disruptor}"
CELLS="${CELLS:-platform:8 virtual:200 virtual:1000}"
DISRUPTOR="${DISRUPTOR:-3.4.4}"
PORT="${PORT:-18082}"
PROFILE=(); [[ "$V" == 3.* ]] && PROFILE=(-Pline3x)
rm -rf target
mvn -q -Dcore.version="$V" -Dapi.version="$API" -Ddisruptor.version="$DISRUPTOR" "${PROFILE[@]+"${PROFILE[@]}"}" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
RAW="$OUT/raw.tsv"
printf 'config\tkind\tthreads\tevents\twritten\thandover_ms\tdrained_ms\talloc_b_per_event\tp50_ns\tp99_ns\tp999_ns\tmax_ns\theap_held_mb\n' >"$RAW"
for C in $CONFIGS; do
  for CELL in $CELLS; do
    K="${CELL%%:*}"; N="${CELL##*:}"
    for F in $(seq 1 "$FORKS"); do
      rm -f target/one.tsv
      "$JAVA" -Xmx512m -cp target/classes bench.SlowHttpSink "$PORT" "$DELAY_MS" >/dev/null 2>&1 &
      SINK=$!
      for _ in $(seq 1 40); do curl -s -o /dev/null "http://127.0.0.1:$PORT/count" && break; sleep 0.25; done
      perl -e 'alarm shift; exec @ARGV' 300 "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -Dbench.sink="http://127.0.0.1:$PORT" -Dbench.warmPerThread=125 -cp "$CP" bench.Main "$C" "$K" "$N" "$TOTAL" target/one.tsv 2>&1 | head -c 20000 >"$OUT/$C-$K-$N-$F.txt"
      kill "$SINK" 2>/dev/null; wait "$SINK" 2>/dev/null
      if [[ -s target/one.tsv ]]; then cat target/one.tsv >>"$RAW"; else printf '%s\t%s\t%s\tFAILED\n' "$C" "$K" "$N" >>"$RAW"; fi
    done
  done
done
{
  echo "log4j-core $V, disruptor $DISRUPTOR, $("$JAVA" -version 2>&1 | head -1), HTTP appender to a local sink that waits $DELAY_MS ms per event, $TOTAL events, $FORKS forks"
  python3 summarize.py "$RAW"
} | tee "$OUT/result.txt"
exit 0
