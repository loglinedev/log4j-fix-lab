#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
JARS=""
if [ -d "$ARG" ]; then JARS="$(cd "$ARG" && pwd)"; fi
cd "$(dirname "$0")"
HERE="$(pwd)"
mkdir -p "../output/$L"
OUT="$(cd "../output/$L" && pwd)"
if [ -n "$JARS" ]; then
  if ! ls "$JARS"/log4j-core-*.jar >/dev/null 2>&1; then echo "no log4j-core jar in $JARS" >&2; exit 2; fi
  if ls "$JARS"/log4j-plugins-*.jar >/dev/null 2>&1; then RESOLVE=3.0.0-beta3; else RESOLVE=2.26.1; fi
else
  RESOLVE="$ARG"
fi
case "$RESOLVE" in
  3.*) API="${API_VERSION:-2.24.3}"; PROP=log4j.configuration.location ;;
  *) API="${API_VERSION:-$RESOLVE}"; PROP=log4j2.configurationFile ;;
esac
mvn -q -Dlog4j.version="$RESOLVE" -Dlog4j.api.version="$API" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="$HERE/target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  r=""
  if [ -n "$JARS" ] && [[ "$a" == log4j-* ]]; then r=$(ls "$JARS"/"$a"-[0-9]*.jar 2>/dev/null | head -1 || true); fi
  if [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
echo "classpath-log4j: $(tr ':' '\n' <<< "$CP" | grep -o 'log4j-[a-z0-9-]*-[0-9][^/]*\.jar' | tr '\n' ' ')" | tee "$OUT/classpath.txt"
echo "property: -D$PROP=log4j2.xml" | tee -a "$OUT/classpath.txt"
for MODE in reporter minimal sweep; do
  RUN="$HERE/target/run-$MODE"
  mkdir -p "$RUN/target"
  cp "src/main/config/$MODE-log4j2.xml" "$RUN/log4j2.xml"
  rm -f "$RUN/target/host.log" "$OUT/$MODE-app.log"
  case "$MODE" in
    reporter) MARKER="target/host.log"; TEXT=""; INVALID="Console:bogusAttr"; MUST="fileName,Appender references must contain a reference" ;;
    minimal) MARKER="$OUT/minimal-app.log"; TEXT="MIN4488 hello"; INVALID=""; MUST="fileName" ;;
    sweep) MARKER="$OUT/sweep-app.log"; TEXT="SWP4488 hello"; INVALID=""; MUST="port,host,failover" ;;
  esac
  (cd "$RUN" && perl -e 'alarm 120; exec @ARGV' java -Xmx256m -Doutdir="$OUT" -Dmode="$MODE" \
    -Dmarker.file="$MARKER" -Dmarker.text="$TEXT" -Dtruly.invalid="$INVALID" -Dmust.report="$MUST" \
    -D"$PROP"=log4j2.xml -cp "$CP" Repro >"$OUT/$MODE-stdout.txt" 2> >(head -c 300000 >"$OUT/$MODE-status.txt")) || true
  wait
  grep -E '^(mode|status-lines|status|reported-as-invalid|PASS|FAIL|RESULT)' "$OUT/$MODE-stdout.txt" | tee "$OUT/$MODE-result.txt"
done
