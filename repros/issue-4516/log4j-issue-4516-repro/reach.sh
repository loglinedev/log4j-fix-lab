#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [SETTINGS=\"...\"] [CASES=\"...\"] reach.sh <1.2.17 | 2.x.y release> [runs] [events]}"
RUNS="${2:-5}"
EVENTS="${3:-100}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output/reach-$VERSION"
LIB="$HERE/target/reach-lib"
CLASSES="$HERE/target/reach-classes"
CENTRAL="https://repo1.maven.org/maven2"
mkdir -p "$LIB" "$CLASSES" "$OUT"

fetch() {
  local path="$1" name expected actual
  name="$(basename "$path")"
  if [ ! -s "$LIB/$name" ]; then
    curl -sSfL --max-time 120 -o "$LIB/$name" "$CENTRAL/$path"
  fi
  expected="$(curl -sSfL --max-time 60 "$CENTRAL/$path.sha1" | cut -c1-40)"
  actual="$(shasum -a 1 "$LIB/$name" | cut -c1-40)"
  [ "$expected" = "$actual" ] || { echo "sha1 of $name differs from Maven Central" >&2; exit 2; }
  echo "$LIB/$name"
}

LOG4J1="$(fetch log4j/log4j/1.2.17/log4j-1.2.17.jar)"
javac --release 8 -nowarn -cp "$LOG4J1" -d "$CLASSES" "$HERE/src/main/java/repro/ReachApp.java" 2> "$HERE/target/reach-javac.log" || { head -c 4000 "$HERE/target/reach-javac.log"; exit 1; }

if [ "$VERSION" = "1.2.17" ]; then
  JARS="$LOG4J1"
else
  JARS=""
  for A in log4j-api log4j-core log4j-1.2-api; do
    JARS="$JARS$(fetch org/apache/logging/log4j/$A/$VERSION/$A-$VERSION.jar):"
  done
  JARS="${JARS%:}"
fi

{
  echo "java: $(java -version 2>&1 | head -1)"
  echo "$JARS" | tr ':' '\n' | while read -r JAR; do
    echo "$(shasum -a 256 "$JAR" | cut -c1-64)  $(basename "$JAR")  (sha1 matches Maven Central)"
  done
} > "$OUT/jars.txt"

SUMMARY="$OUT/summary.txt"
: > "$SUMMARY"

for SETTING in ${SETTINGS:-xml-property xml-classpath xml-domconfigurator properties-property properties-classpath properties-propertyconfigurator}; do
  FORMAT="${SETTING%%-*}"
  for TEMPLATE in ${CASES:-$(cd "$HERE/src/configs-reach" && ls *."$FORMAT")}; do
    CASE="${TEMPLATE%.*}"
    for RUN in $(seq 1 "$RUNS"); do
      WORK="$HERE/target/reach-work/$VERSION/$SETTING/$CASE"
      if [ -d "$WORK" ]; then
        find "$WORK" -type f -delete
      fi
      mkdir -p "$WORK/logs" "$WORK/cp" "$WORK/conf"
      CP="$CLASSES:$JARS"
      JVM_ARGS=()
      APP_ARGS=("$EVENTS")
      case "$SETTING" in
        *-property)
          CONFIG="$WORK/conf/app-log4j.$FORMAT"
          JVM_ARGS=("-Dlog4j.configuration=file:$CONFIG")
          ;;
        *-classpath)
          CONFIG="$WORK/cp/log4j.$FORMAT"
          JVM_ARGS=(-Dlog4j1.compatibility=true)
          CP="$WORK/cp:$CP"
          ;;
        xml-domconfigurator)
          CONFIG="$WORK/conf/app-log4j.xml"
          JVM_ARGS=(-Dlog4j1.compatibility=true)
          APP_ARGS=("$EVENTS" dom "$CONFIG")
          ;;
        properties-propertyconfigurator)
          CONFIG="$WORK/conf/app-log4j.properties"
          JVM_ARGS=(-Dlog4j1.compatibility=true)
          APP_ARGS=("$EVENTS" properties "$CONFIG")
          ;;
        *)
          echo "unknown setting $SETTING" >&2
          exit 2
          ;;
      esac
      sed "s|@DIR@|$WORK/logs|g" "$HERE/src/configs-reach/$TEMPLATE" > "$CONFIG"
      CONSOLE="$WORK/console.txt"
      set +e
      perl -e 'alarm 60; exec @ARGV' java -Xmx256m "${JVM_ARGS[@]}" -cp "$CP" repro.ReachApp "${APP_ARGS[@]}" 2>&1 | head -c 20000 > "$CONSOLE"
      RC="${PIPESTATUS[0]}"
      set -e
      DELIVERED=0
      if [ -f "$WORK/logs/used.log" ]; then
        DELIVERED="$(grep -c 'event ' "$WORK/logs/used.log" || true)"
      fi
      UNUSED=no
      if [ -e "$WORK/logs/unused.log" ]; then
        UNUSED=yes
      fi
      ERRORS="$(grep -c -E ' ERROR |^log4j:ERROR' "$CONSOLE" || true)"
      FIRST="$(grep -m1 -E ' ERROR |^log4j:ERROR|^log4j:WARN| WARN ' "$CONSOLE" | sed "s|$WORK|<work>|g" | cut -c1-160 || true)"
      echo "$SETTING | $CASE | run $RUN | delivered $DELIVERED/$EVENTS | unused.log created: $UNUSED | error lines: $ERRORS | exit $RC | ${FIRST:-no warning or error}" | tee -a "$SUMMARY"
      if [ "$RUN" = "1" ]; then
        sed "s|$WORK|<work>|g" "$CONSOLE" | cut -c1-300 | head -40 > "$OUT/${SETTING}__${CASE}.txt"
      fi
    done
  done
done
