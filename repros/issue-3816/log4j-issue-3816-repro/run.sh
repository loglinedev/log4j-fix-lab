#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [JAR_DIR=dir] [RESULT=name] [JAVA_OPTS=...] run.sh <2.x.y release | label for the two jars in JAR_DIR>}"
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
    curl -sSfL --max-time 30 -o "$LIB/$name" "$CENTRAL/$path"
  fi
  echo "$LIB/$name"
}

if [ -n "${JAR_DIR:-}" ]; then
  COUNT=$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | wc -l | tr -d ' ')
  [ "$COUNT" = "2" ] || { echo "JAR_DIR must hold exactly the log4j-api and log4j-core jars, found $COUNT" >&2; exit 2; }
  CP="$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | sort | tr '\n' ':')"
else
  CP=""
  for A in log4j-api log4j-core; do
    CP="$CP$(fetch org/apache/logging/log4j/$A/$VERSION/$A-$VERSION.jar):"
  done
fi

javac --release 8 -nowarn -cp "$CP" -d "$HERE/target/classes" "$HERE"/src/main/java/*.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }

RESULT="$OUT/${RESULT:-result-legacy}.txt"
{
  echo "== %d legacy n patterns on $VERSION ${JAVA_OPTS--Dlog4j2.instantFormatter=legacy} =="
  perl -e 'alarm 60; exec @ARGV' java -Xmx128m -Duser.timezone=UTC ${JAVA_OPTS--Dlog4j2.instantFormatter=legacy} -cp "$HERE/target/classes:$CP" Sweep 2>&1 \
    | head -c 60000 | grep -v '^[[:space:]]*at ' | sed -e 's/^[0-9-]\{10\}T[0-9:.,]*Z //' | cut -c1-320
  echo "exit: ${PIPESTATUS[0]}"
} > "$RESULT" 2>&1 || true
cat "$RESULT"
