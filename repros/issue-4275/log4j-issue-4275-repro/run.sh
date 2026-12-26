#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
ARG="${1:?usage: run.sh <log4j version | jars dir> [label] [disruptor version]}"
L="${2:-$(basename "$ARG")}"
DISRUPTOR="${3:-4.0.0}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-api-[0-9]*.jar "$ARG"/log4j-core-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $ARG has no log4j-api and log4j-core jar; rebuild it as the README says" >&2; exit 2; }
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
OUT="../output/$L/disruptor-$DISRUPTOR"; mkdir -p "$OUT"
mvn -q -Dlog4j.version="$RESOLVE" -Ddisruptor.version="$DISRUPTOR" clean package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
SELECTOR=-Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector
{ echo "version=$L disruptor=$DISRUPTOR"; echo "jars=$(tr ':' '\n' <<<"$CP" | grep -oE '(log4j-[a-z-]+|disruptor)-[0-9][^/]*\.jar' | tr '\n' ' ')"; } > "$OUT/result.txt"
run() {
  local name="$1" config="$2"; shift 2
  local log="$PWD/$OUT/$name.log"
  perl -e 'alarm shift; exec @ARGV' 60 java -Xmx256m -Dout="$log" -Dlog4j2.configurationFile="target/classes/$config" "$@" -cp "$CP" ThreadNameScenario 2>&1 | head -c 20000 > "$OUT/$name.txt" || true
  { echo "--- $name: $config $*"; sed 's/^/  /' "$OUT/$name.txt"; } >> "$OUT/result.txt"
}
perl -e 'alarm shift; exec @ARGV' 60 java -Xmx256m -cp "$CP" AsyncThreadNameExample 2>&1 | head -c 20000 > "$OUT/reporter.txt" || true
{ echo "--- reporter: AsyncThreadNameExample and log4j2.xml from the issue, unchanged"; sed 's/^/  /' "$OUT/reporter.txt"; } >> "$OUT/result.txt"
run all-uncached-threadlocals log4j2-all.xml "$SELECTOR" -Dlog4j2.asyncLoggerThreadNameStrategy=UNCACHED -Dlog4j2.enableThreadlocals=true
run all-default-strategy log4j2-all.xml "$SELECTOR"
run all-uncached-no-threadlocals log4j2-all.xml "$SELECTOR" -Dlog4j2.asyncLoggerThreadNameStrategy=UNCACHED -Dlog4j2.enableThreadlocals=false
run all-uncached-vararg-translator log4j2-all.xml "$SELECTOR" -Dlog4j2.asyncLoggerThreadNameStrategy=UNCACHED -Dscenario.vararg=true
run all-cached-threadlocals log4j2-all.xml "$SELECTOR" -Dlog4j2.asyncLoggerThreadNameStrategy=CACHED -Dlog4j2.enableThreadlocals=true
run mixed-uncached-threadlocals log4j2-mixed.xml -Dlog4j2.asyncLoggerThreadNameStrategy=UNCACHED -Dlog4j2.enableThreadlocals=true
run mixed-uncached-no-threadlocals log4j2-mixed.xml -Dlog4j2.asyncLoggerThreadNameStrategy=UNCACHED -Dlog4j2.enableThreadlocals=false
cat "$OUT/result.txt"
