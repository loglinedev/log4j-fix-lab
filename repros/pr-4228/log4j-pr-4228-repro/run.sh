#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | dir with log4j-api and log4j-core jars> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ -d "$ARG" ]; then
  J="$(cd "$ARG" && pwd)"
  API=$(ls "$J"/log4j-api-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
  CORE=$(ls "$J"/log4j-core-[0-9]*.jar 2>/dev/null | grep -v -e sources -e javadoc -e tests | head -1 || true)
else
  R="$HOME/.m2/repository/org/apache/logging/log4j"
  API="$R/log4j-api/$ARG/log4j-api-$ARG.jar"; CORE="$R/log4j-core/$ARG/log4j-core-$ARG.jar"
  if [ ! -s "$API" ] || [ ! -s "$CORE" ]; then
    mvn -q -Dlog4j.version="$ARG" dependency:resolve >/dev/null
  fi
fi
[ -n "$API" ] && [ -s "$API" ] && [ -n "$CORE" ] && [ -s "$CORE" ] || { echo "no log4j-api and log4j-core jar for $ARG; rebuild the jar directory as the README says" >&2; exit 2; }
OUT="$HERE/../output/$L"; mkdir -p "$OUT" "$HERE/target"
KIND=log4j.plugin.processor.minAllowedMessageKind
IDS="-Alog4j.graalvm.groupId=repro -Alog4j.graalvm.artifactId=tiny"
compile() {
  local name="$1"; shift
  local work; work=$(mktemp -d "$HERE/target/work-XXXXXX")
  local rc=0
  perl -e 'alarm 120; exec @ARGV' javac -J-Xmx256m -cp "$API:$CORE" -d "$work" "$@" src/main/java/repro/TinyPlugin.java 2>&1 | head -c 20000 > "$OUT/$name.txt" || rc=$?
  {
    echo "== $name: javac $*"
    sed 's/^/  | /' "$OUT/$name.txt"
    echo "  compiler lines: $(wc -l < "$OUT/$name.txt" | tr -d ' ')  with [Log4j]: $(grep -c '\[Log4j\]' "$OUT/$name.txt" || true)  exit: $rc"
    echo "  Log4j2Plugins.dat: $(find "$work" -name Log4j2Plugins.dat | wc -l | tr -d ' ')  reflect-config.json: $(find "$work" -name reflect-config.json | sed "s|$work/||" | tr '\n' ' ')"
  } >> "$OUT/result.txt"
}
{
  echo "label=$L"
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "javac: $(javac -version 2>&1 | head -1)"
} > "$OUT/result.txt"
compile A-no-options
compile B-graalvm-ids $IDS
compile C-ids-kind-NOTE $IDS -A$KIND=NOTE
compile D-ids-kind-WARNING $IDS -A$KIND=WARNING
compile E-no-ids-kind-WARNING -A$KIND=WARNING
compile F-no-ids-kind-ERROR -A$KIND=ERROR
compile G-ids-kind-bogus $IDS -A$KIND=bogus
cat "$OUT/result.txt"
