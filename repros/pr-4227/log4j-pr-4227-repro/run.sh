#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-api-[0-9]*.jar "$ARG"/log4j-core-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $ARG has no log4j-api and log4j-core jar; rebuild it as the README says" >&2; exit 2; }
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
STAMP="$(date -u +%Y%m%dT%H%M%SZ)"
OUT="../output/$L/$STAMP"; mkdir -p "$OUT/logs"
mvn -q -Dlog4j.version="$RESOLVE" clean package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
{ echo "version=$L run=$STAMP"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
perl -e 'alarm shift; exec @ARGV' 90 java -Xmx256m -cp "$CP" DirectWriteScenario "$OUT/logs" 2>&1 | head -c 20000 >> "$OUT/result.txt" || true
cat "$OUT/result.txt"
