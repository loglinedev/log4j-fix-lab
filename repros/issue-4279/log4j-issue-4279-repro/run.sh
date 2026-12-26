#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-api-[0-9]*.jar "$ARG"/log4j-core-[0-9]*.jar "$ARG"/log4j-layout-template-json-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $ARG has no log4j-api, log4j-core and log4j-layout-template-json jar; rebuild it as the README says" >&2; exit 2; }
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
OUT="../output/$L"; mkdir -p "$OUT"
mvn -q -Dlog4j.version="$RESOLVE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
{ echo "version=$L"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
ulimit -f 204800
set +e
perl -e 'alarm 60; exec @ARGV' java -Xmx256m -Xss512k -Dlog4j2.configurationFile=target/classes/log4j2.xml -cp "$CP" org.apache.logging.repro.Main 2>"$OUT/stderr.raw" | head -c 20000 | cut -c1-260 >> "$OUT/result.txt"
RC=${PIPESTATUS[0]}
set -e
echo "exit: $RC" >> "$OUT/result.txt"
head -c 20000 "$OUT/stderr.raw" | grep -vE '^\s+at ' | cut -c1-300 | head -40 > "$OUT/stderr.txt" || true
rm -f "$OUT/stderr.raw"
for f in ex exq xex rex; do
  [ -f "target/out-$f.log" ] && head -c 3000 "target/out-$f.log" | grep -vE '^\s+at ' | head -30 > "$OUT/out-$f.head.txt" || true
done
cat "$OUT/result.txt"
