#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [RUNS=5] [CELLS='name ...'] reach.sh <1.2.17 | 2.x.y release>}"
RUNS="${RUNS:-5}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output/reach-$VERSION"
M2="$HOME/.m2/repository"
CENTRAL="https://repo1.maven.org/maven2"
LIB="$HERE/target/lib"
CLASSES="$HERE/target/classes"
mkdir -p "$LIB" "$CLASSES" "$OUT"

fetch() {
  local path="$1" name
  name="$(basename "$path")"
  if [ -f "$M2/$path" ]; then
    echo "$M2/$path"
    return
  fi
  if [ ! -s "$LIB/$name" ]; then
    curl -sSfL --max-time 60 -o "$LIB/$name" "$CENTRAL/$path"
  fi
  echo "$LIB/$name"
}

LOG4J1="$(fetch log4j/log4j/1.2.17/log4j-1.2.17.jar)"
javac --release 8 -nowarn -cp "$LOG4J1" -d "$CLASSES" "$HERE"/src/main/java/repro/Reach.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }

JARS=()
if [ "$VERSION" = "1.2.17" ]; then
  JARS=("$LOG4J1")
else
  for A in log4j-api log4j-core log4j-1.2-api; do
    JARS+=("$(fetch org/apache/logging/log4j/$A/$VERSION/$A-$VERSION.jar)")
  done
fi
CP="$(IFS=:; echo "${JARS[*]}")"
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "runs a cell: $RUNS"
  for J in "${JARS[@]}"; do
    echo "jar: $(basename "$J") sha256 $(shasum -a 256 "$J" | cut -d' ' -f1)"
  done
} > "$OUT/jars.txt"

ALL="reporter compat-reset-configure compat-basic-reset-configure compat-reset-key-file compat-reset-dom-configure compat-classpath-startup-reset-configure compat-classpath-startup-reset-key l1config-startup-reset-only l1config-startup-reset-key l1config-startup-reset-configure l2config-reset-only l2config-reset-configure workaround-compat-configure-no-reset workaround-compat-reset-configure-refetch control-l2config-no-reset"
: > "$OUT/results.txt"
for CELL in ${CELLS:-$ALL}; do
  PROPS=(); EXTRA_CP=""; SCENARIO=""; CONFIG=""; STARTUP=""
  case "$CELL" in
    reporter) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=reporter ;;
    compat-reset-configure) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=reset-configure; CONFIG=log4j1.properties ;;
    compat-basic-reset-configure) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=basic-reset-configure; CONFIG=log4j1.properties ;;
    compat-reset-key-file) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=configure; CONFIG=log4j1-reset-key.properties ;;
    compat-reset-dom-configure) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=reset-dom-configure; CONFIG=log4j1.xml ;;
    compat-classpath-startup-reset-configure) PROPS=(-Dlog4j1.compatibility=true); STARTUP=log4j1.properties; SCENARIO=reset-configure; CONFIG=log4j1.properties ;;
    compat-classpath-startup-reset-key) PROPS=(-Dlog4j1.compatibility=true); STARTUP=log4j1-reset-key.properties; SCENARIO=none ;;
    l1config-startup-reset-only) PROPS=(-Dlog4j.configuration=FILE:log4j1.properties); SCENARIO=reset-only ;;
    l1config-startup-reset-key) PROPS=(-Dlog4j.configuration=FILE:log4j1-reset-key.properties); SCENARIO=none ;;
    l1config-startup-reset-configure) PROPS=(-Dlog4j.configuration=FILE:log4j1.properties); SCENARIO=reset-configure; CONFIG=log4j1.properties ;;
    l2config-reset-only) PROPS=(-Dlog4j2.configurationFile=log4j2.xml); SCENARIO=reset-only ;;
    l2config-reset-configure) PROPS=(-Dlog4j2.configurationFile=log4j2.xml); SCENARIO=reset-configure; CONFIG=log4j1.properties ;;
    workaround-compat-configure-no-reset) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=configure; CONFIG=log4j1.properties ;;
    workaround-compat-reset-configure-refetch) PROPS=(-Dlog4j1.compatibility=true); SCENARIO=reset-configure-refetch; CONFIG=log4j1.properties ;;
    control-l2config-no-reset) PROPS=(-Dlog4j2.configurationFile=log4j2.xml); SCENARIO=none ;;
    *) echo "unknown cell $CELL" >&2; exit 2 ;;
  esac
  if [ "$VERSION" = "1.2.17" ] && [[ "$CELL" == *l2config* ]]; then
    echo "CELL $CELL | not run: a Log4j 2 configuration file does not apply to Log4j 1.2.17" | tee -a "$OUT/results.txt"
    continue
  fi
  EARLY=0; LATE=0; REFETCH=0; DONE=0
  for RUN in $(seq 1 "$RUNS"); do
    WORK="$(mktemp -d "$HERE/target/work-XXXXXX")"
    cp "$HERE"/config/* "$WORK/"
    if [ -n "$STARTUP" ]; then
      mkdir "$WORK/startup"
      cp "$HERE/config/$STARTUP" "$WORK/startup/log4j.properties"
      EXTRA_CP=":$WORK/startup"
    fi
    RUN_PROPS=()
    for PROP in "${PROPS[@]}"; do
      RUN_PROPS+=("${PROP/FILE:/file:$WORK/}")
    done
    LOG="$OUT/$CELL-run$RUN.log"
    ( cd "$WORK" && perl -e 'alarm 60; exec @ARGV' java -Xmx256m "${RUN_PROPS[@]}" -cp "$CLASSES:$CP$EXTRA_CP" repro.Reach "$SCENARIO" $CONFIG 2>&1 || echo "EXIT $?" ) \
      | head -c 4000 | sed -e "s|$WORK|<work>|g" -e "s|$HOME|~|g" | cut -c1-300 > "$LOG" || true
    if [ "$SCENARIO" = "reporter" ]; then
      SOURCE="$LOG"; NEEDLE='^DEBUG - lost$'; LATE_NEEDLE='^no late logger in the reported snippet$'
    else
      SOURCE="$WORK/out.log"; NEEDLE='repro.early: early-line$'; LATE_NEEDLE='repro.late: late-line$'
      if [ -f "$SOURCE" ]; then
        { echo "--- out.log"; head -c 2000 "$SOURCE"; } >> "$LOG"
      else
        echo "--- out.log: not created" >> "$LOG"
      fi
    fi
    if [ -f "$SOURCE" ]; then
      if grep -q "$NEEDLE" "$SOURCE"; then EARLY=$((EARLY + 1)); fi
      if grep -q "$LATE_NEEDLE" "$SOURCE"; then LATE=$((LATE + 1)); fi
      if grep -q 'repro.early: refetched-line$' "$SOURCE"; then REFETCH=$((REFETCH + 1)); fi
    fi
    if grep -q '^STATE ' "$LOG"; then DONE=$((DONE + 1)); fi
    find "$WORK" -type f -delete
    find "$WORK" -depth -type d -delete
  done
  LINE="CELL $CELL | main finished $DONE of $RUNS | early logger's line written $EARLY of $RUNS"
  if [ "$SCENARIO" != "reporter" ]; then
    LINE="$LINE | late logger's line written $LATE of $RUNS"
  fi
  if [ "$SCENARIO" = "reset-configure-refetch" ]; then
    LINE="$LINE | re-fetched logger's line written $REFETCH of $RUNS"
  fi
  echo "$LINE" | tee -a "$OUT/results.txt"
done
