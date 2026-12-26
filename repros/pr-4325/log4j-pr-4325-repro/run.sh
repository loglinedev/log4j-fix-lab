#!/bin/bash
set -euo pipefail
ARG="${1:?usage: run.sh <log4j version | directory with every jar of the class path> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
HERE="$PWD"
mkdir -p target
if [ -d "$ARG" ]; then
  J="$(cd "$ARG" && pwd)"
  ls "$J"/log4j-api-[0-9]*.jar "$J"/log4j-core-[0-9]*.jar >/dev/null 2>&1 || { echo "jar directory $J has no log4j-api and log4j-core jar; rebuild it as the README says" >&2; exit 2; }
  CP=$(ls "$J"/*.jar | tr '\n' ':')
else
  case "$ARG" in 3.*) POM=pom-3x.xml ;; *) POM=pom.xml ;; esac
  mvn -q -f "$POM" -Dlog4j.version="$ARG" dependency:build-classpath -Dmdep.outputFile="$HERE/target/cp-$ARG.txt" >/dev/null
  CP="$(cat "target/cp-$ARG.txt"):"
fi
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
WORK="$HERE/target/work-$L"; CLASSES="$HERE/target/classes-$L"; mkdir -p "$WORK" "$CLASSES"
javac -nowarn -d "$CLASSES" -cp "$CP" src/main/java/Repro.java
{
  echo "label: $L"
  echo "jars: $(tr ':' '\n' <<<"$CP" | sed -E 's|.*/||' | grep -v '^$' | tr '\n' ' ')"
} > "$OUT/classpath.txt"
ulimit -f 40960
RC=0
perl -e 'alarm 240; exec @ARGV' java -Xmx256m -cp "$CLASSES:$CP" Repro "$WORK" "$OUT/result.txt" "$WORK/fd1.bin" "$WORK/fd2.bin" \
  > "$WORK/fd1.bin" 2> "$WORK/fd2.bin" || RC=$?
echo "exit code: $RC" >> "$OUT/classpath.txt"
cat "$OUT/classpath.txt" "$OUT/result.txt"
