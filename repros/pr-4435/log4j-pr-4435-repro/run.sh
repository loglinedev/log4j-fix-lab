#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with log4j-api, log4j-core and log4j-jul jars of one build> <label>}"
cd "$(dirname "$0")"
BASE=2.26.1
if [ "$V" = head ]; then
  J="${2:?jar dir}"; L="${3:?label}"
  for a in log4j-api log4j-core log4j-jul; do
    ls "$J"/$a-*.jar >/dev/null 2>&1 || { echo "no $a jar in $J"; exit 2; }
  done
  mvn -q -Dlog4j.version="$BASE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  THIRD="$(tr ':' '\n' < target/cp.txt | grep -v '/org/apache/logging/log4j/' | paste -sd: -)"
  CP="target/classes:$(ls "$J"/log4j-api-*.jar | head -1):$(ls "$J"/log4j-core-*.jar | head -1):$(ls "$J"/log4j-jul-*.jar | head -1):$THIRD"
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
  CP="target/classes:$(cat target/cp.txt)"
fi
OUT="../output/$L"; mkdir -p "$OUT"
echo "classpath: $CP" | tr ':' '\n' | grep -E 'classpath|log4j|groovy-jsr223|nashorn' > "$OUT/result.txt"
for s in ${SCENARIOS:-S1 S2 S3 S4 S5 S6}; do
  echo "== $s" | tee -a "$OUT/result.txt"
  JUL=""
  case "$s" in S2|S3|S4) JUL="-Djava.util.logging.manager=org.apache.logging.log4j.jul.LogManager";; esac
  { java -Xmx256m $JUL -cp "$CP" Repro "$s" 2>&1 || true; } | cut -c1-600 | awk -v raw="$OUT/$s.first200.txt" '
    NR <= 200 { print > raw }
    /^(INFO|WARN|ERROR|DEBUG) / { c[$0]++; if (!($0 in o)) { o[$0] = ++n; k[n] = $0 } }
    / main (ERROR|WARN) / { st++; if (st == 1) first = $0 }
    /StackOverflowError/ { so++ }
    /^RESULT / { res = $0 }
    END {
      for (i = 1; i <= n && i <= 6; i++) printf "console: %s  (x%d)\n", k[i], c[k[i]]
      printf "status logger lines: %d%s\n", st, (st ? "; first: " first : "")
      printf "lines naming StackOverflowError: %d; total lines: %d\n", so, NR
      print (res == "" ? "no RESULT line" : res)
    }' | cut -c1-420 | tee -a "$OUT/result.txt"
done
