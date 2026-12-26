#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j 2.x version>   (FORKS, EVENTS override the run settings)}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
FORKS="${FORKS:-5}"; EVENTS="${EVENTS:-400000}"
rm -rf target
mvn -q -Dcore.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
RAW="$OUT/raw.tsv"; : >"$RAW"
for C in plain chained chained-async; do
  for F in $(seq 1 "$FORKS"); do
    perl -e 'alarm shift; exec @ARGV' 300 "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -cp "$CP" probe.Main "$C" "$EVENTS" 2>"$OUT/$C-$F.err" | head -c 4000 >>"$RAW"
  done
done
rm -f target/app.log
{
  echo "log4j-core $V, $("$JAVA" -version 2>&1 | head -1), $EVENTS events on 8 threads, HMAC-SHA256 chain, $FORKS JVM runs"
  python3 - "$RAW" <<'PY'
import collections, sys
rows = collections.OrderedDict()
for line in open(sys.argv[1]):
    p = line.rstrip("\n").split("\t")
    if len(p) >= 4: rows.setdefault(p[0], []).append(p)
def span(v): return f"{min(v):.0f}-{max(v):.0f}"
print("config | runs | B/event | elapsed ms | lines written | untouched file | one line edited | one line deleted | last 1000 lines cut off")
for c, runs in rows.items():
    a = [float(r[2]) for r in runs]; t = [float(r[3]) for r in runs]
    if len(runs[0]) > 4:
        col = lambda i: "/".join(sorted({("detected" if r[i].startswith("broken") else r[i]) for r in runs}))
        print(" | ".join([c, str(len(runs)), span(a), span(t), "/".join(sorted({r[4] for r in runs})), col(5), col(7), col(8), col(9)]))
    else:
        print(" | ".join([c, str(len(runs)), span(a), span(t), "-", "-", "-", "-", "-"]))
PY
} | tee "$OUT/result.txt"
exit 0
