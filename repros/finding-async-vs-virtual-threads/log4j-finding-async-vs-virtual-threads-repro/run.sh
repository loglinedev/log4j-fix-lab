#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]   (FORKS, TOTAL, CONFIGS, CELLS, DISRUPTOR, JVM_ARGS override the run settings)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-$V}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
FORKS="${FORKS:-7}"
TOTAL="${TOTAL:-1000000}"
CONFIGS="${CONFIGS:-sync async-queue async-disruptor}"
CELLS="${CELLS:-platform:8 virtual:1000 virtual:100000}"
DISRUPTOR="${DISRUPTOR:-4.0.0}"
JVM_ARGS="${JVM_ARGS:--Xms3g -Xmx3g}"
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
      rm -f target/bench.log target/one.tsv
      perl -e 'alarm shift; exec @ARGV' 300 "$JAVA" $JVM_ARGS -Dbench.out=target -cp "$CP" bench.Main "$C" "$K" "$N" "$TOTAL" target/one.tsv 2>&1 | head -c 20000 >"$OUT/$C-$K-$N-$F.txt"
      if [[ -s target/one.tsv ]]; then cat target/one.tsv >>"$RAW"; else printf '%s\t%s\t%s\tFAILED\n' "$C" "$K" "$N" >>"$RAW"; fi
      rm -f target/bench.log
    done
  done
done
{
  echo "log4j-core $V, disruptor $DISRUPTOR, $("$JAVA" -version 2>&1 | head -1), $JVM_ARGS, $TOTAL events, $FORKS forks"
  python3 summarize.py "$RAW"
} | tee "$OUT/result.txt"
exit 0
