#!/bin/bash
set -euo pipefail
USAGE="usage: run.sh <log4j version> [runs] [seconds] [setting ...]"
V="${1:?$USAGE}"; RUNS="${2:-5}"; SECONDS_TO_WRITE="${3:-10}"; shift $(( $# < 3 ? $# : 3 ))
cd "$(dirname "$0")"
HERE="$PWD"
SETTINGS=("$@")
if [ ${#SETTINGS[@]} -eq 0 ]; then
  SETTINGS=(reporter no-temp max-1000 nomax nomax-delete-30d index-min level-9 no-compress zip size-only time-only direct direct-max-1000)
fi
M2="$HOME/.m2/repository"
JARS="$HERE/target/jars/$V"; mkdir -p "$JARS"
fetch() {
  local group="$1" artifact="$2" version="$3" file="$2-$3.jar"
  local local_copy="$M2/$group/$artifact/$version/$file"
  if [ ! -f "$JARS/$file" ]; then
    if [ -f "$local_copy" ]; then
      cp "$local_copy" "$JARS/$file"
    else
      curl -fsS -o "$JARS/$file" "https://repo1.maven.org/maven2/$group/$artifact/$version/$file"
    fi
  fi
  local central
  central="$(curl -fsS "https://repo1.maven.org/maven2/$group/$artifact/$version/$file.sha1" | cut -c1-40)"
  local mine
  mine="$(shasum -a 1 "$JARS/$file" | cut -c1-40)"
  [ "$central" = "$mine" ] || { echo "sha1 of $file differs from Maven Central" >&2; exit 1; }
  echo "$file sha256 $(shasum -a 256 "$JARS/$file" | cut -c1-64) (sha1 equals Maven Central)"
}
JAVA_HOME="$(/usr/libexec/java_home -v 21)"; export JAVA_HOME
JAVA="$JAVA_HOME/bin/java"; JAVAC="$JAVA_HOME/bin/javac"
OUT="$HERE/../output/reach-$V"; mkdir -p "$OUT"
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "java: $("$JAVA" -version 2>&1 | head -1)"
  echo "runs per setting: $RUNS, seconds of writing per run: $SECONDS_TO_WRITE"
  fetch org/apache/logging/log4j log4j-api "$V"
  fetch org/apache/logging/log4j log4j-core "$V"
  fetch org/apache/logging/log4j log4j-slf4j-impl "$V"
  fetch org/slf4j slf4j-api 1.7.36
} | tee -a "$OUT/setup.txt"
CP="$JARS/log4j-api-$V.jar:$JARS/log4j-core-$V.jar:$JARS/log4j-slf4j-impl-$V.jar:$JARS/slf4j-api-1.7.36.jar"
CLASSES="$HERE/target/classes-$V"; mkdir -p "$CLASSES"
"$JAVAC" -proc:none -d "$CLASSES" -cp "$CP" src/main/java/Writer.java src/main/java/Counter.java
for setting in "${SETTINGS[@]}"; do
  RESULT="$OUT/$setting.txt"
  : > "$RESULT"
  for run in $(seq 1 "$RUNS"); do
    WORK="$(mktemp -d "$HERE/target/work-XXXXXX")"
    cd "$WORK"
    WRITER="$("$JAVA" -Xmx256m -Dlog4j2.configurationFile="$HERE/src/main/resources/settings/$setting.xml" \
      -cp "$CP:$CLASSES" Writer "$SECONDS_TO_WRITE" inproc 2>&1 | head -c 4000 | tr '\n' ' ' || true)"
    WRITTEN="$(echo "$WRITER" | sed -n 's/.*written=\([0-9]*\).*/\1/p')"
    if [ -n "$WRITTEN" ] && [ -d log ]; then
      COUNT="$("$JAVA" -Xmx256m -cp "$CLASSES" Counter log "$WRITTEN" 2>&1 | head -c 4000 | tr '\n' ' ' || true)"
    else
      COUNT="not counted"
    fi
    cd "$HERE"
    rm -rf "$WORK"
    echo "$setting run $run | writer: $WRITER| after exit: $COUNT" | tee -a "$RESULT"
  done
done
