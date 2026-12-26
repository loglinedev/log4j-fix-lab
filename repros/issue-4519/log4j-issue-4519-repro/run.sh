#!/bin/bash
set -euo pipefail
REF="${1:?usage: run.sh <git ref of logging-log4j2: origin/2.x, a sha, a tag> [label]}"
cd "$(dirname "$0")"
HERE="$PWD"
REPO="${LOG4J_REPO:-$HOME/apache/logging-log4j2}"
JDK8="${JDK8:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home}"
JDK17="${JDK17:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
JDK21="${JDK21:-$HOME/Library/Java/JavaVirtualMachines/ms-21.0.12.1/Contents/Home}"
JDK22="${JDK22:-$HOME/Library/Java/JavaVirtualMachines/temurin-22.0.2/Contents/Home}"
MODES="${MODES:-ci17 local17 local21 local22}"
SHA=$(git -C "$REPO" rev-parse --short=10 "$REF^{commit}")
LABEL="${2:-$SHA}"
SRC="${SRC_DIR:-$HERE/target/src-$SHA}"
OUT="${OUT_DIR:-$HERE/../output}/$LABEL"
mkdir -p "$HERE/target" "$OUT"
if [ ! -f "$SRC/pom.xml" ]; then
  mkdir -p "$SRC"
  git -C "$REPO" archive "$SHA" | tar -x -C "$SRC"
fi
TC="$HERE/target/toolchains.xml"
sed -e "s|@JDK8@|$JDK8|" -e "s|@JDK17@|$JDK17|" "$HERE/src/toolchains.xml" > "$TC"
for MODE in $MODES; do
  case "$MODE" in
    ci17)    JH="$JDK17"; CIV=true ; FORK= ;;
    local17) JH="$JDK17"; CIV= ; FORK= ;;
    local21) JH="$JDK17"; CIV= ; FORK="-Djvm=$JDK21/bin/java" ;;
    local22) JH="$JDK17"; CIV= ; FORK="-Djvm=$JDK22/bin/java" ;;
    *) echo "unknown mode $MODE" >&2; exit 2 ;;
  esac
  LOG="$OUT/$MODE.log"
  {
    echo "ref: $REF ($SHA)  mode: $MODE  CI=${CIV:-<unset>}"
    echo "maven runs on: $("$JH/bin/java" -version 2>&1 | head -1)${FORK:+, test JVMs forked with $FORK}"
    echo "java 8 toolchain: $("$JDK8/bin/java" -version 2>&1 | head -1) ($JDK8)"
  } > "$OUT/$MODE.txt"
  set +e
  (
    cd "$SRC"
    if [ -n "$CIV" ]; then export CI=true; else unset CI; fi
    JAVA_HOME="$JH" ./mvnw -t "$TC" --show-version --batch-mode --errors --no-transfer-progress \
      -DtrimStackTrace=false $FORK ${MVN_ARGS:-} -pl log4j-api-test -am clean verify 2>&1 | head -c 12000000 > "$LOG"
  )
  set -e
  python3 -I "$HERE/src/report.py" "$SRC/log4j-api-test" "$LOG" "$OUT/$MODE.tsv" >> "$OUT/$MODE.txt"
  cat "$OUT/$MODE.txt"
done
