#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-api-[0-9]*.jar "$ARG"/log4j-core-[0-9]*.jar "$ARG"/log4j-cassandra-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $ARG has no log4j-api, log4j-core and log4j-cassandra jar; rebuild it as the README says" >&2; exit 2; }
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
{ echo "version=$L"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE '(log4j-[a-z-]+|h2|cassandra-driver-core)-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
for S in stub stub-strict cassandra cassandra-strict jdbc-h2 jdbc-h2-strict; do
  set +e
  perl -e 'alarm 90; exec @ARGV' java -Xmx256m -cp "$CP" Repro "$S" 2>"$OUT/stderr-$S.raw" | head -c 20000 >"$OUT/$S.txt"
  RC=${PIPESTATUS[0]}
  set -e
  head -c 20000 "$OUT/stderr-$S.raw" | grep -vE '^\s+at |^SLF4J' | sed -E 's/:[0-9]{5}/:<port>/g' | cut -c1-300 >"$OUT/stderr-$S.txt" || true
  rm -f "$OUT/stderr-$S.raw"
  case "$RC" in
    0) EXIT="JVM exited on its own after main returned (exit 0)" ;;
    3) EXIT="HANG: JVM still alive 12 s after main returned, halted by the repro's watchdog (exit 3)" ;;
    *) EXIT="exit $RC" ;;
  esac
  { echo "== $S =="; sed -E 's/:[0-9]{5}/:<port>/g' "$OUT/$S.txt" | cut -c1-300 | sed 's/^/  /'; echo "  jvm: $EXIT"; echo; } >> "$OUT/result.txt"
done
cat "$OUT/result.txt"
