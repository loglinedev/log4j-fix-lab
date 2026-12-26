#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <log4j2 clone> <label>}"
cd "$(dirname "$0")"
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}"
mkdir -p target
if [ "$V" = head ]; then
  C="${2:?clone path}"; L="${3:?label}"
  mvn -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt 2>&1 | tail -5
  pick() { ls "$C"/"$1"/target/"$1"-*-SNAPSHOT.jar | grep -v -e sources -e javadoc -e tests | head -1; }
  REST=$(tr ':' '\n' < target/cp.txt | grep -v '/org/apache/logging/log4j/' | paste -sd: -)
  CP="$(pick log4j-api-test):$(pick log4j-api):$REST"
else
  L="${2:-$V}"
  mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile=target/cp.txt 2>&1 | tail -5
  CP="$(cat target/cp.txt)"
fi
OUT="../output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
R="$OUT/result.txt"
{ echo "java: $("${JAVA_BIN}java" -version 2>&1 | head -1)"; echo "classpath: $CP"; } > "$R"
for s in s0 s1; do
  echo "== $s" | tee -a "$R"
  rm -rf "target/$s"; mkdir -p "target/$s"
  if "${JAVA_BIN}javac" -nowarn -cp "$CP" -d "target/$s" src/$s/*.java > "target/$s.javac.txt" 2>&1; then
    echo "compile: ok" | tee -a "$R"
    "${JAVA_BIN}java" -cp "$CP" org.junit.platform.console.ConsoleLauncher execute \
      --class-path "target/$s" --scan-class-path "target/$s" --include-engine junit-jupiter \
      --disable-banner --details=tree 2>&1 \
      | grep -E 'after all tests|tests (found|successful|failed|aborted|skipped)|\[(OK|X|A)\]|✔|✘|aborted|Exception' \
      | sed -E 's/\x1b\[[0-9;]*m//g' | head -40 | tee -a "$R"
  else
    echo "compile: FAILED" | tee -a "$R"
    grep -E 'error:|symbol:' "target/$s.javac.txt" | head -8 | tee -a "$R"
  fi
done
