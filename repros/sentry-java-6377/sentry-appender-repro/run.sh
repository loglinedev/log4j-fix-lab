#!/bin/bash
set -uo pipefail
COMPILE_WITH=2.26.1
V="${1:?usage: run.sh <log4j version> <dir with sentry and sentry-log4j2 jars> <label> [extra jvm args]}"
JARS="${2:?dir with sentry and sentry-log4j2 jars}"
L="${3:?label}"
shift 3
cd "$(dirname "$0")"
OUT="../output/sentry-appender-$L"; rm -rf "$OUT" target; mkdir -p "$OUT" target/classes
mvn -q -Dlog4j.version="$COMPILE_WITH" dependency:build-classpath -Dmdep.outputFile=target/cp-compile.txt >"$OUT/mvn.txt" 2>&1 || { echo "mvn failed, see $OUT/mvn.txt"; exit 1; }
mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile=target/cp.txt >>"$OUT/mvn.txt" 2>&1 || { echo "mvn failed, see $OUT/mvn.txt"; exit 1; }
SENTRY="$(ls "$JARS"/sentry-[0-9]*.jar | head -1):$(ls "$JARS"/sentry-log4j2-*.jar | head -1)"
javac -nowarn -cp "$SENTRY:$(cat target/cp-compile.txt)" -d target/classes src/main/java/*.java 2>>"$OUT/mvn.txt" || { echo "javac failed, see $OUT/mvn.txt"; exit 1; }
cp src/main/resources/log4j2.xml target/classes/
java "$@" -cp "target/classes:$SENTRY:$(cat target/cp.txt)" SentryRepro > "$OUT/result.txt" 2>&1
cat "$OUT/result.txt"
