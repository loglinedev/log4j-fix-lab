#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
PAIRS="${PAIRS:-reporter:2.20.0:3.2.3 old:2.9.0:3.0.0 new:2.23.0:3.3.0}"
cd "$(dirname "$0")"
if [ -d "$ARG" ]; then
  ARG="$(cd "$ARG" && pwd)"
  ls "$ARG"/log4j-core-[0-9]*.jar "$ARG"/log4j-api-[0-9]*.jar >/dev/null
  V=2.26.1
else
  V="$ARG"
fi
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
OUT="../output/$L"; mkdir -p "$OUT"; OUT="$(cd "$OUT" && pwd)"
RES="$OUT/result.tsv"; : > "$RES"
RSRC="$(pwd)/src/main/resources"
for pair in $PAIRS; do
  IFS=: read -r AGE J2 J3 <<<"$pair"
  cp_for() {
    mvn -q -P"$1" -Dlog4j.version="$V" -Dapi.version="$API" -Djackson2.version="$J2" -Djackson3.version="$J3" \
      package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
    local cp="$(pwd)/target/classes"
    for e in $(tr ':' ' ' < target/cp.txt); do
      a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
      if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then cp="$cp:$r"; else cp="$cp:$e"; fi
    done
    echo "$cp"
  }
  DB=""; case "$J2" in 2.[0-9].*) DB=",j2db";; esac
  CP="$(cp_for "${BOTH:-j3,j2}$DB")"; J2ONLY="$(cp_for "j2$DB")"; J3ONLY="$(cp_for j3)"
  NOJACKSON="$(tr ':' '\n' <<<"$CP" | grep -vE '/jackson/|snakeyaml' | paste -sd: -)"
  for cell in "j2-$J2+j3-$J3" "j2-$J2" "j3-$J3"; do
    case "$cell" in *+*) RUNCP="$CP";; j2-*) RUNCP="$J2ONLY";; *) RUNCP="$J3ONLY";; esac
    for mode in reporter minimal; do
      D="$OUT/$cell/$mode"; mkdir -p "$D"
      cp "$RSRC/$mode-log4j2.yaml" "$D/log4j2.yaml"
      tr ':' '\n' <<<"$RUNCP" | grep -E 'log4j-|jackson|snakeyaml' | xargs -n1 basename | tr '\n' ' ' > "$D/jars.txt"
      ( cd "$D" && java -Dlog4j2.configurationFile=log4j2.yaml -Dlog4j2.StatusLogger.level=WARN -cp "$RUNCP" Repro "$mode" \
          2> >(grep -m 12 -E 'Exception|Error|ERROR|WARN' | cut -c1-260 > status.txt) \
          | grep -E '^RESULT' | cut -c1-400 | sed "s|^RESULT|$cell|" >> "$RES" ) || echo "$cell	$mode	JVM-EXIT-NONZERO" >> "$RES"
    done
    if ! grep -q "^$cell	" "$RES"; then echo "STOP: $cell produced no output"; exit 1; fi
  done
done
echo "version=$L java=$(java -version 2>&1 | head -1)" > "$OUT/env.txt"
python3 -I "$(pwd)/pivot.py" "$RES" > "$OUT/matrix.md"
cat "$OUT/matrix.md"
