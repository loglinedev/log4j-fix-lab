#!/bin/bash
set -euo pipefail
L="${1:?usage: run.sh <label> [jar dir]; without a jar dir the label is a log4j-core version on Maven Central (2.26.1, 3.0.0-beta3); with one, the 3.0.0-beta3 classpath is used and every log4j-* jar found in the dir replaces the released one}"
J="${2:-}"
cd "$(dirname "$0")"
OUT="../output/$L"
RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$RUN"
mvn -q package >/dev/null
if [ -n "$J" ]; then V=3.0.0-beta3; else V="$L"; fi
mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < "target/cp-$V.txt"); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -n "$J" ] && [[ "$a" == log4j-* ]] && r=$(ls "$J"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
if [ -n "$J" ] && [ -z "$(ls "$J"/log4j-core-*.jar 2>/dev/null)" ]; then echo "no log4j-core jar in $J"; exit 2; fi
R="$OUT/result.txt"
A="$PWD/src/main/resources/workout-A.xml"
B="$PWD/src/main/resources/workout-B.xml"
NODESKTOP=java.base,java.xml,java.management,java.naming,java.logging,java.sql,java.scripting,java.compiler,java.instrument,java.rmi,java.net.http,jdk.management,jdk.unsupported
{
  echo "label=$L run=$(basename "$RUN")"
  echo "log4j jars: $(echo "$CP" | tr ':' '\n' | grep '/log4j-' | xargs -n1 basename | tr '\n' ' ')"
  echo "## S1 Micrometer Log4j2Metrics, compiled against Log4j Core 2.26.1"
  java -Xmx256m -Dlog4j2.configurationFile="$A" -Dlog4j.configuration.location="$A" -cp "$CP" MicrometerRepro "$B" 2>&1 | head -c 60000 | tee "$RUN/S1.txt" | grep -E '^CHECK|^[AB]\||Exception|Error' | cut -c1-400 || true
  echo "## S2 no java.desktop module (--limit-modules)"
  java -Xmx256m --limit-modules "$NODESKTOP" -Dlog4j2.configurationFile="$A" -Dlog4j.configuration.location="$A" -cp "$CP" NoDesktopRepro "$B" 2>&1 | head -c 60000 | tee "$RUN/S2.txt" | grep -E '^CHECK|^[AB]\||Exception|Error' | cut -c1-400 || true
} | tee "$R"
