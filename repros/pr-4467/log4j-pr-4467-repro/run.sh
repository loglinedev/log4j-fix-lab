#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label] [disruptor version]}"
L="${2:-$(basename "$ARG")}"
DIS="${3:-4.0.0}"
cd "$(dirname "$0")"
OUT="../output/$L/disruptor-$DIS"
mkdir -p "$OUT" target/classes target/werror
if [ -d "$ARG" ]; then
  RESOLVE="$BASELINE"
  for a in log4j-api log4j-core; do
    ls "$ARG"/"$a"-[0-9]*.jar >/dev/null 2>&1 || { echo "no $a jar in $ARG" >&2; exit 2; }
  done
else
  RESOLVE="$ARG"
fi
mvn -q -Dlog4j.version="$RESOLVE" -Ddisruptor.version="$DIS" dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
LIB=""
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then LIB="$LIB:$r"; else LIB="$LIB:$e"; fi
done
LIB="${LIB#:}"
javac --release 8 -Xlint:deprecation -cp "$LIB" -d target/classes src/main/java/Repro.java 2>&1 | head -c 20000 > "$OUT/javac.txt"
set +e
javac --release 8 -Xlint:deprecation -Werror -cp "$LIB" -d target/werror src/main/java/Repro.java >/dev/null 2>&1
WERROR=$?
set -e
cp src/main/resources/log4j2.xml target/classes/log4j2.xml
{ java -Dlog4j2.configurationFile=target/classes/log4j2.xml \
    -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector \
    -cp "target/classes:$LIB" Repro 2>&1 || true; } | head -c 20000 > "$OUT/run.txt"
{
  echo "version=$L disruptor=$DIS"
  echo "jars=$(tr ':' '\n' <<<"$LIB" | grep -oE '(log4j-[a-z-]+|disruptor)-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo "javac -Xlint:deprecation warnings=$(grep -c 'warning: \[deprecation\]' "$OUT/javac.txt" || true)"
  sed 's/^/  /' "$OUT/javac.txt"
  echo "javac -Werror exit=$WERROR"
  echo "run:"
  sed 's/^/  /' "$OUT/run.txt"
} > "$OUT/result.txt"
cat "$OUT/result.txt"
