#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [JAR_DIR=dir] [FACTORY=1] [CONFIGS=file] run.sh <1.2.17 | 2.x.y release | label for the three jars in JAR_DIR>}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output/$VERSION"
LIB="$HERE/target/lib"
M2="$HOME/.m2/repository"
CENTRAL="https://repo1.maven.org/maven2"
mkdir -p "$LIB" "$HERE/target/classes" "$OUT"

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
javac --release 8 -nowarn -cp "$LOG4J1" -d "$HERE/target/classes" "$HERE"/src/main/java/repro/*.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }

JVM_ARGS=()
if [ "$VERSION" = "1.2.17" ]; then
  CP="$LOG4J1"
elif [ -n "${JAR_DIR:-}" ]; then
  COUNT=$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | wc -l | tr -d ' ')
  [ "$COUNT" = "3" ] || { echo "JAR_DIR must hold exactly log4j-api, log4j-core and log4j-1.2-api jars, found $COUNT" >&2; exit 2; }
  CP="$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | sort | tr '\n' ':')"
  JVM_ARGS=(-Dlog4j1.compatibility=true)
else
  CP=""
  for A in log4j-api log4j-core log4j-1.2-api; do
    CP="$CP$(fetch org/apache/logging/log4j/$A/$VERSION/$A-$VERSION.jar):"
  done
  JVM_ARGS=(-Dlog4j1.compatibility=true)
fi

if [ "${FACTORY:-}" = "1" ]; then
  JVM_ARGS=(-Dlog4j.configurationFactory=org.apache.log4j.config.Log4j1ConfigurationFactory -Drepro.configurationFile=true)
  OUT="$OUT-Log4j1ConfigurationFactory"
  mkdir -p "$OUT"
fi

for CONFIG in ${CONFIGS:-$(cd "$HERE/src/configs" && ls)}; do
  NAME="${CONFIG%.*}-${CONFIG##*.}"
  WORK="$HERE/target/work/$VERSION/$NAME"
  if [ -d "$WORK" ]; then
    find "$WORK" -type f -delete
  fi
  mkdir -p "$WORK"
  {
    echo "== $CONFIG on $VERSION =="
    perl -e 'alarm 60; exec @ARGV' java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$HERE/target/classes:$CP" repro.Repro "$HERE/src/configs/$CONFIG" "$WORK" 2>&1 \
      | head -c 20000 | sed -e "s|$WORK|<work>|g" -e 's/:[0-9]\{4,5\}/:<port>/g' -e 's/value="[0-9]\{4,5\}"/value="<port>"/' | cut -c1-400
    echo "exit: ${PIPESTATUS[0]}"
    for F in "$WORK"/*.log; do
      [ -f "$F" ] && echo "content of $(basename "$F"): $(head -c 300 "$F" | tr '\n' '|')"
    done
    echo
  } > "$OUT/$NAME.txt" 2>&1 || true
  cat "$OUT/$NAME.txt"
done
