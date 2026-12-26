#!/bin/bash
set -euo pipefail
LABEL="${1:?usage: run.sh <label> <checkout of apache/logging-log4j-jakarta>}"
CHECKOUT="${2:?usage: run.sh <label> <checkout of apache/logging-log4j-jakarta>}"
cd "$(dirname "$0")"
OUT="$PWD/../output/$LABEL"
mkdir -p "$OUT"
export WEB_SRC="$CHECKOUT/log4j-jakarta-web/src/main/java"
git -C "$CHECKOUT" rev-parse HEAD > "$OUT/source-commit.txt"
mvn -q -B clean compile exec:java 2>&1 | tail -c 20000 > "$OUT/run.log" || true
grep -E "^(getCookies|control|CASE)|COMPILATION ERROR|BUILD FAILURE" "$OUT/run.log" | cut -c1-400
