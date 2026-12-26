#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label] [quick]}"
L="${2:-$(basename "$ARG")}"
MODE="${3:-full}"
cd "$(dirname "$0")"
OUT="../output/$L"; mkdir -p "$OUT"
if [ -d "$ARG" ]; then
  RESOLVE="$BASELINE"
  for a in log4j-api log4j-core; do
    ls "$ARG"/"$a"-[0-9]*.jar >/dev/null 2>&1 || { echo "missing $a jar in $ARG" >&2; exit 2; }
  done
else
  RESOLVE="$ARG"
fi
mvn -q -Dlog4j.version="$RESOLVE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
echo "$CP" | tr ':' '\n' | grep -E 'log4j-' | sed 's|.*/||' > "$OUT/classpath.txt"
java -Xmx256m -Duser.timezone=UTC -Drepro.out="$OUT" \
  -Dlog4j.Clock='org.apache.logging.log4j.core.filter.Repro$FixedClock' \
  -Dlog4j.configurationFile=log4j2-repro.xml \
  -cp "$CP" org.apache.logging.log4j.core.filter.Repro "$MODE" 2>&1 >"$OUT/result.txt" | head -c 20000 > "$OUT/status.txt" || true
cat "$OUT/result.txt"
