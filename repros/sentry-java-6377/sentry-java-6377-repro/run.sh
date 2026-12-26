#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version> [label]}"
L="${2:-$V}"
cd "$(dirname "$0")"
OUT="../output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
mvn -q -Dlog4j.version="$V" clean package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/mvn.txt" 2>&1 || { echo "mvn failed, see $OUT/mvn.txt"; exit 1; }
CP="target/classes:$(cat target/cp.txt)"
{
  echo "== runtime: what an appender reads from LogEvent.getMessage() =="
  java -Dlog4j2.StatusLogger.level=WARN -cp "$CP" Repro 2>&1
  for f in InterfaceCall ConcreteCall CustomMessage; do
    echo
    echo "== javac -Xlint:deprecation -Werror lint/$f.java =="
    rm -rf target/lint; mkdir -p target/lint
    if javac -Xlint:deprecation -Werror -cp "$CP" -d target/lint "lint/$f.java" 2>&1; then
      echo "COMPILES, no warning"
      if [ "$f" = CustomMessage ]; then java -cp "target/lint:$CP" CustomMessage 2>&1; fi
    else
      echo "COMPILE FAILS"
    fi
  done
} > "$OUT/result.txt"
cat "$OUT/result.txt"
