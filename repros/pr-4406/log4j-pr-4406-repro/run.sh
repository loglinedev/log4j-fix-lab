#!/bin/bash
set -euo pipefail
BASELINE=3.0.0-beta3
ARG="${1:?usage: run.sh <log4j-core 3.x version | jars dir> [label] [log4j-api version]}"
L="${2:-$(basename "$ARG")}"
API="${3:-2.24.1}"
ZONES="${ZONES:-UTC America/Phoenix GMT-18:00 Asia/Kolkata}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-core-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $ARG has no log4j-core jar; rebuild it as the README says" >&2; exit 2; }
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
OUT="../output/$L"; mkdir -p "$OUT"
mvn -q -Dlog4j.version="$RESOLVE" -Dlog4j.api.version="$API" clean package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
{ echo "version=$L"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
for Z in $ZONES; do
  F="$OUT/cron-$(tr '/:' '__' <<<"$Z").txt"
  perl -e 'alarm shift; exec @ARGV' 60 java -Xmx128m -Duser.timezone="$Z" -cp "$CP" CronScenario 2>&1 | head -c 20000 > "$F" || true
  { echo "--- -Duser.timezone=$Z"; cat "$F"; } >> "$OUT/result.txt"
done
cat "$OUT/result.txt"
