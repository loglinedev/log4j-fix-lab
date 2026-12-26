#!/bin/zsh
set -e
V="${1:?usage: run.sh <log4j version on Central> [runs] | run.sh head <jar dir with log4j-api and log4j-core> <label> [runs]}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"; RUNS="${4:-1}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-core jar in $J" >&2; exit 2; }
  LIB="$API:$CORE"
else
  L="$V"; RUNS="${2:-1}"
  mkdir -p target
  [ -s "target/cp-$V.txt" ] || mvn -q -o -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null 2>&1 \
    || mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null
  LIB=$(cat "target/cp-$V.txt")
fi
PERIODS="${PERIODS:-5}"
SCEN="${SCEN:-R D40 D3 W WZ}"
C="target/classes-$L"
OUT="../output/$L"
mkdir -p "$C" "$OUT"
javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/Repro.java
cp src/main/resources/*.xml "$C/"
DIRECT=no
case "$L" in 3.*) ;; *) javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/org/apache/logging/log4j/core/appender/rolling/Issue4527DirectCall.java && DIRECT=yes ;; esac
jvm() {
  perl -e 'alarm shift; exec @ARGV' 60 java -Xmx128m -cp "$C:$LIB" "$@" 2>&1 | head -c 200000 | grep -vE '^\s+at |^\s+\.\.\. ' | cut -c1-400 || true
}
R="$OUT/result.txt"
for N in $(seq 1 "$RUNS"); do
  RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
  mkdir -p "$RUN"
  echo "#### $L run $N of $RUNS · $(basename "$RUN") · jars: $(echo "$LIB" | tr ':' '\n' | grep -E 'log4j-(api|core)-' | xargs -n1 basename | tr '\n' ' ')" | tee -a "$R"
  if [ "$DIRECT" = yes ] && [ "$SCEN" = "R D40 D3 W WZ" ]; then
    jvm org.apache.logging.log4j.core.appender.rolling.Issue4527DirectCall "$RUN/T" | tee "$RUN/T.txt" | grep -E '^SIG|ERROR|Exception' | tee -a "$R"
  fi
  for S in ${=SCEN}; do
    jvm Repro "$S" "$RUN/$S/logs" "$PERIODS" | tee "$RUN/$S.txt" | grep -E '^SIG|ERROR|Exception' | tee -a "$R"
  done
done
