#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j 2.x version>   (FORKS, REQUESTS, FAIL_EVERY override the run settings)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd .. && pwd)/output/${LABEL:-$V}"; rm -rf "$OUT"; mkdir -p "$OUT"
FORKS="${FORKS:-7}"
REQUESTS="${REQUESTS:-200000}"
FAIL_EVERY="${FAIL_EVERY:-100}"
rm -rf target build
EXTRA=()
if [[ "$V" == 3.* ]]; then
  mkdir -p build/src3x/probe
  cp src/main/java/probe/Main.java src-3x/probe/RequestBufferAppender.java build/src3x/probe/
  EXTRA=(-Dsrc.dir=build/src3x -Dprocessor.artifact=log4j-plugin-processor)
fi
mvn -q -Dcore.version="$V" -Dapi.version="$API" "${EXTRA[@]+"${EXTRA[@]}"}" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
RAW="$OUT/raw.tsv"
printf 'mode\trequests\tfailed\tfailed_full_trail\tfailed_partial\tlines\tbytes\telapsed_ms\talloc_b_per_request\n' >"$RAW"
CELLS="${CELLS:-all-debug:platform info-only:platform buffered:platform all-debug:virtual info-only:virtual buffered:virtual}"
for CELL in $CELLS; do
  M="${CELL%%:*}"; K="${CELL##*:}"
  for F in $(seq 1 "$FORKS"); do
    rm -f target/app.log target/one.tsv
    perl -e 'alarm shift; exec @ARGV' 300 "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -cp "$CP" probe.Main "$M" "$REQUESTS" "$FAIL_EVERY" target/one.tsv "$K" 2>&1 | head -c 20000 >"$OUT/$M-$K-$F.txt"
    if [[ -s target/one.tsv ]]; then cat target/one.tsv >>"$RAW"; else printf '%s\tFAILED\n' "$M" >>"$RAW"; fi
    rm -f target/app.log
  done
done
{
  echo "log4j-core $V, $("$JAVA" -version 2>&1 | head -1), $REQUESTS requests on 8 threads, 2 INFO + 8 DEBUG lines each, 1 in $FAIL_EVERY ends with an ERROR, $FORKS forks"
  python3 - "$RAW" <<'PY'
import collections, sys
rows = collections.OrderedDict()
with open(sys.argv[1]) as handle:
    next(handle)
    for line in handle:
        parts = line.rstrip("\n").split("\t")
        rows.setdefault(parts[0], [])
        if parts[1] != "FAILED":
            rows[parts[0]].append([float(x) for x in parts[1:]])
def span(values, scale=1.0, digits=0):
    low, high = min(values) / scale, max(values) / scale
    return f"{low:.{digits}f}" if round(low, digits) == round(high, digits) else f"{low:.{digits}f}-{high:.{digits}f}"
print("mode | runs | failed requests | with full trail | lines written | MB written | elapsed ms | B/request")
for mode, runs in rows.items():
    if not runs:
        print(mode, "| 0 (failed)")
        continue
    c = list(zip(*runs))
    print(" | ".join([mode, str(len(runs)), span(c[1]), span(c[2]), span(c[4]), span(c[5], 1e6, 1), span(c[6]), span(c[7])]))
PY
} | tee "$OUT/result.txt"
exit 0
