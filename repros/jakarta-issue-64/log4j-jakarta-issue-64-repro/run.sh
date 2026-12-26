#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j-jakarta-web version>}"
cd "$(dirname "$0")"
OUT="$PWD/../output/$V"; mkdir -p "$OUT" target/classes-$V
mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null
CP="$(cat target/cp-$V.txt)"
{
  echo "log4j-jakarta-web: $V"
  echo "classpath: $(tr ':' '\n' < target/cp-$V.txt | sed 's|.*/||' | tr '\n' ' ')"
  echo "java: $(java -version 2>&1 | head -1)"
  javac -d "target/classes-$V" -cp "$CP" src/main/java/Repro.java
  perl -e 'alarm 60; exec @ARGV' java -Xmx128m -cp "target/classes-$V:$CP" Repro 2>&1 | head -c 20000 || true
} 2>&1 | tee "$OUT/result.txt"
