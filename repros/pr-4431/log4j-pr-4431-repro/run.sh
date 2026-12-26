#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | dir holding log4j-api-*.jar> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
OUT="../output/$L"; mkdir -p "$OUT"
: > "$OUT/result.txt"; : > "$OUT/stdout.txt"; : > "$OUT/stderr.txt"
if [ -d "$ARG" ]; then
  ls "$ARG"/log4j-api-[0-9]*.jar >/dev/null 2>&1 || { echo "no log4j-api jar in $ARG, nothing run" >&2; exit 2; }
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
mvn -q -Dlog4j.version="$RESOLVE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
echo "classpath: $CP" >> "$OUT/result.txt"
java -version 2>&1 | head -1 >> "$OUT/result.txt"
POLICY="$(pwd)/src/main/policy/named-properties-only.policy"
runcase() {
  local mode="$1" expected="$2"; shift 2
  java "$@" -cp "$CP" Repro "$mode" "$expected" 2>&1 >>"$OUT/stdout.txt" | head -c 200000 >>"$OUT/stderr.txt" || echo "exit=$? $mode" >> "$OUT/result.txt"
}
runcase control INFO -Dlog4j2.StatusLogger.level=INFO
runcase deny-props INFO -Dlog4j2.StatusLogger.level=INFO
LOG4J_STATUS_LOGGER_LEVEL=DEBUG runcase deny-env DEBUG
if [ -f "$POLICY" ]; then
  runcase policy INFO -Djava.security.manager=default -Djava.security.policy=="$POLICY" -Dlog4j2.StatusLogger.level=INFO
fi
cat "$OUT/stdout.txt" >> "$OUT/result.txt"
cat "$OUT/result.txt"
