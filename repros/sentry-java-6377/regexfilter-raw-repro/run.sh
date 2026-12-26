#!/bin/bash
set -uo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> <label> [extra jvm args]}"
L="${2:?label}"
shift 2
cd "$(dirname "$0")"
OUT="../output/regexfilter-$L"; rm -rf "$OUT"; mkdir -p "$OUT"
if [ -d "$ARG" ]; then RESOLVE="$BASELINE"; else RESOLVE="$ARG"; fi
mvn -q -Dlog4j.version="$RESOLVE" clean package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/mvn.txt" 2>&1 || { echo "mvn failed, see $OUT/mvn.txt"; exit 1; }
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
: > "$OUT/result.txt"
for c in appender appenderref logger context; do
  o=$(java "$@" -Dlog4j2.configurationFile="$c.xml" -cp "$CP" RegexRepro 2>&1)
  head=$(echo "$o" | grep -m1 '^log4j-core')
  one=DROPPED; echo "$o" | grep -q 'PASSED FILTER: user a did 1' && one=passes
  two=DROPPED; echo "$o" | grep -q 'PASSED FILTER: user b did 2' && two=passes
  printf '%-12s | info(String, Object...): %-8s | ParameterizedMessage: %-8s | %s\n' "$c" "$one" "$two" "$head" >> "$OUT/result.txt"
  echo "$o" | grep -E 'ERROR|WARN' | head -3 | sed 's/^/  status: /' >> "$OUT/result.txt"
done
cat "$OUT/result.txt"
