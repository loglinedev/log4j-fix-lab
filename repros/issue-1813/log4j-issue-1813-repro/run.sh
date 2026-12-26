#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j version>}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$V"; rm -rf "$OUT"; mkdir -p "$OUT"
rm -rf target
mvn -q -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
java -Dout="$OUT" -Dlog4j2.configurationFile=cfg/log4j2.xml -cp "target/classes:$(cat target/cp.txt)" probe.Main 2>&1 | head -c 20000 >"$OUT/stderr.txt"
for F in pattern.log json.log json-message-object.log; do echo "== $F"; cat "$OUT/$F"; done | tee "$OUT/result.txt"
if grep -q "doc-42" "$OUT/json.log"; then echo "JSON (ECS): PASS, key/value pairs present"; else echo "JSON (ECS): FAIL, key/value pairs missing"; fi | tee -a "$OUT/result.txt"
if head -1 "$OUT/pattern.log" | grep -q "map={.*doc-42"; then echo "PATTERN %K: PASS"; else echo "PATTERN %K: FAIL, pairs not in a map"; fi | tee -a "$OUT/result.txt"
exit 0
