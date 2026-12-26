#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j 2.x version>   (FORKS, EVENTS override the run settings)}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
FORKS="${FORKS:-5}"; EVENTS="${EVENTS:-500000}"
rm -rf target
mvn -q -Dcore.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
RAW="$OUT/raw.tsv"; : >"$RAW"
for C in plain replace-message replace-line json-ecs; do
  perl -e 'alarm shift; exec @ARGV' 120 "$JAVA" -Dbench.out=target -cp "$CP" probe.Main "$C" leak 2>"$OUT/$C-leak.err" | head -c 4000 >>"$RAW"
  head -c 20000 target/app.log >"$OUT/$C-sample.log" 2>/dev/null
done
for C in plain replace-message replace-line; do
  for F in $(seq 1 "$FORKS"); do
    perl -e 'alarm shift; exec @ARGV' 300 "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -cp "$CP" probe.Main "$C" bench "$EVENTS" 2>/dev/null | head -c 4000 >>"$RAW"
  done
done
rm -f target/app.log
{
  echo "log4j-core $V, $("$JAVA" -version 2>&1 | head -1), secrets in five places, configuration only"
  python3 - "$RAW" "$EVENTS" "$FORKS" <<'PY'
import collections, sys
leak = []; bench = collections.OrderedDict()
for line in open(sys.argv[1]):
    p = line.rstrip("\n").split("\t")
    if len(p) > 2 and p[1] == "leak": leak.append(p)
    elif len(p) > 3 and p[1] == "bench": bench.setdefault(p[0], []).append((float(p[2]), float(p[3])))
print("config | message text | message parameter | thread context | exception message | map message field")
for p in leak: print(" | ".join([p[0]] + p[2:]))
print(f"\nallocation and time, {sys.argv[2]} events on one thread, ranges over {sys.argv[3]} JVM runs")
print("config | B/event | elapsed ms")
for c, runs in bench.items():
    a = [r[0] for r in runs]; t = [r[1] for r in runs]
    print(f"{c} | {min(a):.0f}-{max(a):.0f} | {min(t):.0f}-{max(t):.0f}")
PY
} | tee "$OUT/result.txt"
exit 0
