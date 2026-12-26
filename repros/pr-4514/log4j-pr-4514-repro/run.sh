#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
J2SET="${J2SET:-2.9.0 2.23.0}"
J3SET="${J3SET:-3.0.0 3.3.0}"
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
java_run() {
  local cell="$1" mode="$2" cp="$3" cwd="$4"; shift 4
  ( cd "$cwd" && java -Doutdir="$cwd" -Dlog4j2.StatusLogger.level=WARN "$@" -cp "$cp" Probe "$mode" 2> >(grep -m 12 -E 'Exception|Error|ERROR|WARN' | cut -c1-260 > "$cwd/status-$mode.txt") \
      | grep -E '^RESULT' | cut -c1-400 | sed "s|^RESULT	|$cell	$mode · |" >> "$RES" ) || echo "$cell	$mode	JVM-EXIT-NONZERO" >> "$RES"
  if ! grep -q "^$cell	" "$RES"; then echo "$cell	$mode	NO-OUTPUT" >> "$RES"; fi
}
set -- $J3SET; J3OLD="$1"; J3NEW="$2"
set -- $J2SET; J2OLD="$1"; J2NEW="$2"
for pair in "old:$J2OLD:$J3OLD" "new:$J2NEW:$J3NEW"; do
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
  CP="$(cp_for "${BOTH:-j3,j2}")"; J2ONLY="$(cp_for j2)"; J3ONLY="$(cp_for j3)"
  NOJACKSON="$(tr ':' '\n' <<<"$CP" | grep -vE '/jackson/|snakeyaml' | paste -sd: -)"
  for cell in "j2-$J2" "j3-$J3" "j2-$J2+j3-$J3"; do
    case "$cell" in *+*) RUNCP="$CP";; j2-*) RUNCP="$J2ONLY";; *) RUNCP="$J3ONLY";; esac
    D="$OUT/$cell"; mkdir -p "$D"
    tr ':' '\n' <<<"$RUNCP" | grep -E 'log4j-|jackson|snakeyaml' | xargs -n1 basename | tr '\n' ' ' > "$D/jars.txt"
    java_run "$cell" scalars "$RUNCP" "$D"
    cp "$RSRC/reporter-log4j2.yaml" "$D/log4j2.yaml"
    java_run "$cell" reporter "$RUNCP" "$D" -Dlog4j2.configurationFile=log4j2.yaml
    cp "$RSRC/composite-1.yaml" "$RSRC/composite-2.yaml" "$D/"
    java_run "$cell" composite "$RUNCP" "$D" -Dlog4j2.configurationFile=composite-1.yaml,composite-2.yaml
    java_run "$cell" formats "$RUNCP" "$D"
    if [ "$cell" = "j2-$J2" ] && ! grep -q "^$cell	scalars · config	YamlConfiguration:ScalarProbe" "$RES"; then
      echo "STOP: $cell did not load the YAML configuration"; grep "^$cell	" "$RES" | head -5; exit 1
    fi
  done
  if [ "$AGE" = new ]; then
    D="$OUT/no-jackson"; mkdir -p "$D"
    tr ':' '\n' <<<"$NOJACKSON" | grep -E 'log4j-|jackson|snakeyaml' | xargs -n1 basename | tr '\n' ' ' > "$D/jars.txt"
    java_run "no-jackson" formats "$NOJACKSON" "$D"
    if [ -n "${JAVA8_HOME:-}" ]; then
      D="$OUT/no-jackson-java8"; mkdir -p "$D"
      ( cd "$D" && "$JAVA8_HOME/bin/java" -Doutdir="$D" -cp "$NOJACKSON" Probe formats 2> >(grep -m 12 -E 'Exception|Error|ERROR|WARN' | cut -c1-260 > "$D/status-formats.txt") \
          | grep -E '^RESULT' | sed "s|^RESULT	|no-jackson-java8	formats · |" >> "$RES" ) || echo "no-jackson-java8	formats	JVM-EXIT-NONZERO" >> "$RES"
      D="$OUT/j2-$J2-java8"; mkdir -p "$D"
      ( cd "$D" && "$JAVA8_HOME/bin/java" -Doutdir="$D" -cp "$J2ONLY" Probe scalars 2> >(grep -m 12 -E 'Exception|Error|ERROR|WARN' | cut -c1-260 > "$D/status-scalars.txt") \
          | grep -E '^RESULT' | sed "s|^RESULT	|j2-$J2-java8	scalars · |" >> "$RES" ) || echo "j2-$J2-java8	scalars	JVM-EXIT-NONZERO" >> "$RES"
    fi
  fi
done
echo "version=$L java=$(java -version 2>&1 | head -1)" > "$OUT/env.txt"
python3 -I "$(pwd)/pivot.py" "$RES" > "$OUT/matrix.md"
wc -l "$RES"; grep -c "NO" "$OUT/matrix.md" || true
