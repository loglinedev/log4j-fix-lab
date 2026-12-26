#!/bin/bash
set -uo pipefail
USAGE="usage: matrix.sh <prefix> <log4j version | jars dir> \"<commons-compress versions>\" \"<zstd-jni versions>\""
PREFIX="${1:?$USAGE}"; ARG="${2:?$USAGE}"; CCS="${3:?$USAGE}"; ZSS="${4:?$USAGE}"
cd "$(dirname "$0")"
SUMMARY="../output/matrix-$PREFIX.md"
echo "| Log4j | commons-compress | zstd-jni | reporter's steps: \`logs/app-1.log.zst\` | minimal case, \`.zst\` (5) | controls (4) | zstd CLI | first error on StatusLogger |" > "$SUMMARY"
echo "|---|---|---|---|---|---|---|---|" >> "$SUMMARY"
for cc in $CCS; do
  for zs in $ZSS; do
    L="$PREFIX-cc$cc-zstd$zs"
    ./run.sh "$ARG" "$cc" "$zs" "$L" > /dev/null 2>&1
    R="../output/$L/result.txt"
    rep=$(sed -nE 's/^REPORTER ((PASS|FAIL).*)/\1/p' "../output/$L/reporter/result.txt" 2>/dev/null | head -1 | cut -c1-90)
    cell=$(grep -m1 '^CELL' "$R" 2>/dev/null || head -c 120 "$R" 2>/dev/null)
    z=$(sed -nE 's/^CELL zst=([^ ]+) .*/\1/p' <<<"$cell"); c=$(sed -nE 's/^CELL .*controls=(.*)/\1/p' <<<"$cell")
    cli=$(sed -nE 's/^zstd-cli v[0-9.]+ bytesEqual=(.*)/\1/p' "$R" 2>/dev/null)
    err=$(grep -m1 -oE '(NoSuchMethodError|NoClassDefFoundError|UnsatisfiedLinkError|ExceptionInInitializerError|NoSuchFieldError|IOException)[^(]{0,110}' "../output/$L/reporter/status.txt" 2>/dev/null | tr '|' '/' | tr -d '\n')
    echo "| $PREFIX | $cc | $zs | ${rep:-NO RESULT} | ${z:-NO RESULT: $cell} | ${c:--} | ${cli:--} | ${err:-none} |" | tee -a "$SUMMARY"
  done
done
