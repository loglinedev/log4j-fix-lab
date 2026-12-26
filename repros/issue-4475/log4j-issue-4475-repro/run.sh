#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
URL=https://logging.apache.org/xml/ns/log4j-config-2.xsd
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
OUT="../output/$L"; mkdir -p "$OUT" target/xsd
OUTDIR="$(cd "$OUT" && pwd)"
RES=src/main/resources
CONFIGS="$RES/log4j2.xml $RES/log4j2-minimal.xml $RES/log4j2-no-additivity.xml $RES/log4j2-minimal-no-additivity.xml $RES/log4j2-root-additivity.xml $RES/log4j2-charset.xml"

PUB=target/xsd/published.xsd
if curl -sS --max-time 30 -D target/xsd/published.headers -o target/xsd/published.tmp "$URL" && [ -s target/xsd/published.tmp ]; then
  mv target/xsd/published.tmp "$PUB"; date -u +%Y-%m-%dT%H:%M:%SZ > target/xsd/published.fetched
fi
[ -s "$PUB" ] || { echo "no published schema: fetch of $URL failed and no earlier copy in target/xsd"; exit 1; }
{ echo "url=$URL"; echo "fetched=$(cat target/xsd/published.fetched)"
  echo "sha256=$(shasum -a 256 "$PUB" | cut -d' ' -f1)"; echo "bytes=$(wc -c < "$PUB" | tr -d ' ')"
  grep -i -E '^(last-modified|etag):' target/xsd/published.headers | tr -d '\r'
  echo "schema version attribute=$(head -c 400 "$PUB" | grep -o ' version="[^"]*"' | tail -1)"; } > "$OUT/published-xsd.txt"

SCHEMAS="published=$PUB"
for f in ../output/xsd/*.xsd; do [ -e "$f" ] && SCHEMAS="$SCHEMAS $(basename "$f" .xsd)=$f"; done

if [ -d "$ARG" ]; then RESOLVE="$BASELINE"; else RESOLVE="$ARG"; fi
mvn -q -Dlog4j.version="$RESOLVE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
capped() { perl -e 'alarm 120; exec @ARGV' "$@"; }

: > "$OUT/xmllint.txt"; : > "$OUT/jdk-validator.txt"
for s in $SCHEMAS; do
  name="${s%%=*}"; file="${s#*=}"
  echo "== schema $name ($(shasum -a 256 "$file" | cut -c1-12))" | tee -a "$OUT/xmllint.txt" >> "$OUT/jdk-validator.txt"
  for c in $CONFIGS; do
    xmllint --noout --schema "$file" "$c" 2>&1 | sed "s#$RES/##g" | head -40 >> "$OUT/xmllint.txt" || true
  done
  capped java -cp target/classes SchemaCheck "$file" $CONFIGS 2>&1 | head -60 >> "$OUT/jdk-validator.txt" || true
done

capped java -Doutdir="$OUTDIR" -Dlog4j2.StatusLogger.level=WARN -cp "$CP" Additivity \
  $RES/log4j2.xml $RES/runtime-additivity.xml 2>&1 | head -60 > "$OUT/runtime.txt" || true
capped java -Dlog4j2.StatusLogger.level=OFF -cp "$CP" Sweep $SCHEMAS 2>&1 | head -400 > "$OUT/sweep.txt" || true

{ echo "label=$L"
  echo "log4j-jars=$(tr ':' '\n' <<<"$CP" | grep -oE 'log4j-[a-z-]+-[0-9][^/]*\.jar' | tr '\n' ' ')"
  echo "xmllint=$(xmllint --version 2>&1 | head -1)"
  echo "-- published schema"; cat "$OUT/published-xsd.txt"
  echo "-- xmllint"; cat "$OUT/xmllint.txt"
  echo "-- javax.xml.validation"; cat "$OUT/jdk-validator.txt"
  echo "-- runtime"; cat "$OUT/runtime.txt"
  echo "-- sweep (totals; every hit is in sweep.txt)"; grep -E '^(runtime:|schema |    missing|[0-9]+ of )' "$OUT/sweep.txt"; } > "$OUT/result.txt"
cat "$OUT/result.txt"
