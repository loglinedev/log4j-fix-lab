#!/bin/bash
# usage: run.sh <log4j version> [label]
#        run.sh head <dir with log4j-api and log4j-core jars of the PR head> <label>
# env:   FORKS (7)  N_COUNT (1000)  WARM (100000)  N (50000), the same for every mode  SKIP_BENCH
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  mvn -q -o package >/dev/null
  CP="$HERE/target/classes"
  for a in log4j-api log4j-core; do
    f=$(ls "$J"/$a-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
    [ -n "$f" ] && [ -s "$f" ] || { echo "no $a jar in $J" >&2; exit 2; }
    CP="$CP:$f"
  done
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="$HERE/target/classes:$(cat target/cp.txt)"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT/files"
J="java -Xmx128m -XX:+UseSerialGC -Dlog4j2.StatusLogger.level=WARN -cp $CP"
{
  echo "label=$L"
  echo "log4j jars: $(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  $J -Doutdir="$OUT/files" repro.Main count "${N_COUNT:-1000}" 2>&1 | head -c 20000
} | tee "$OUT/count.txt"
{
  set +e
  $J -Doutdir="$OUT/files/crash" repro.Main crashchild 1000 2>&1 | head -c 4000
  echo "child exit status: ${PIPESTATUS[0]}"
  set -e
  echo "lines in bench.log read by this shell after the child died: $(tr -d '\000' < "$OUT/files/crash/bench.log" | grep -c 'event-')"
  echo "file length: $(wc -c < "$OUT/files/crash/bench.log" | tr -d ' ') bytes (the region was never cut back: nothing closed it)"
} | tee "$OUT/crash.txt"
[ -n "${SKIP_BENCH:-}" ] && exit 0
: > "$OUT/bench.txt"
for mode in false true absent; do
  if [ "$mode" = absent ]; then FL=""; else FL="-Dflush=$mode"; fi
  for i in $(seq 1 "${FORKS:-7}"); do
    $J $FL -Doutdir="$OUT/files/bench-$mode" repro.Main bench "${WARM:-100000}" "${N:-50000}" 2>&1 | grep -a RESULT | head -c 2000 | sed "s/^/fork $i /" | tee -a "$OUT/bench.txt"
  done
done
python3 -I - "$OUT/bench.txt" <<'PY' | tee "$OUT/bench-summary.txt"
import re, sys, collections
rows = collections.OrderedDict()
for line in open(sys.argv[1]):
    m = re.search(r'configured=(\S+) getImmediateFlush=(\S+) warmup=(\d+) n=(\d+) ns/event=(\S+) events/s=(\S+) B/event=(\S+)', line)
    if m:
        rows.setdefault((m.group(1), m.group(2), m.group(4)), []).append((float(m.group(5)), float(m.group(6)), float(m.group(7))))
print("| immediateFlush in XML | getImmediateFlush() | events per fork | forks | ns/event min–max | events/s min–max | B/event min–max |")
print("|---|---|---:|---:|---:|---:|---:|")
for (c, g, n), v in rows.items():
    ns = [x[0] for x in v]; ev = [x[1] for x in v]; b = [x[2] for x in v]
    print("| %s | %s | %s | %d | %.0f–%.0f | %.0f–%.0f | %.2f–%.2f |" % (c, g, n, len(v), min(ns), max(ns), min(ev), max(ev), min(b), max(b)))
PY
