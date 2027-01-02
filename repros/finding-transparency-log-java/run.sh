#!/usr/bin/env bash
set -u
cd "$(dirname "$0")"
ENTRIES="${ENTRIES:-70000}"
OUT=output
rm -rf "$OUT" build
mkdir -p "$OUT" build
javac -d build tlog-java-probe/src/probe/TLog.java || exit 1
J="java -cp build probe.TLog"
(cd go-check && go build -o ../build/go-check . ) || exit 1

{
echo "== 1. spec vectors"
$J vectors

echo "== 2. Java writes a log of $ENTRIES entries"
$J write "$OUT/log" "$ENTRIES" example.org/audit | head -4
echo "files: $(find "$OUT/log/tile" -type f | wc -l | tr -d ' ')"

echo "== 3. Java verifies it"
$J verify "$OUT/log"

echo "== 4. Go reference library verifies what Java wrote"
build/go-check "$OUT/log"

echo "== 5. pin the checkpoint, append 5000 entries, verify against the pin"
cp "$OUT/log/checkpoint" "$OUT/pinned"
$J append "$OUT/log" 5000 | head -1
$J verify "$OUT/log" "$OUT/pinned"
build/go-check "$OUT/log"

echo "== 6. tamper: change one byte of entry bundle 3"
cp -R "$OUT/log" "$OUT/edited"
printf 'X' | dd of="$OUT/edited/tile/entries/003" bs=1 seek=20 conv=notrunc 2>/dev/null
$J verify "$OUT/edited" 2>&1 | grep -E "OK|FAIL" | head -2
build/go-check "$OUT/edited" | tail -1

echo "== 7. the key holder cuts the log to its first 60000 entries and signs it again"
cp -R "$OUT/log" "$OUT/cut"
$J forge "$OUT/cut" 60000 -1 | head -1
echo "without a pinned checkpoint:"
$J verify "$OUT/cut" 2>&1 | grep -E "OK|FAIL" | head -2
echo "with the pinned checkpoint:"
$J verify "$OUT/cut" "$OUT/pinned" 2>&1 | grep -E "OK|FAIL" | head -3

echo "== 8. the key holder rewrites entry 10 and signs the whole log again"
cp -R "$OUT/log" "$OUT/rewritten"
$J forge "$OUT/rewritten" 75000 10 | head -1
echo "without a pinned checkpoint:"
$J verify "$OUT/rewritten" 2>&1 | grep -E "OK|FAIL" | head -2
echo "with the pinned checkpoint:"
$J verify "$OUT/rewritten" "$OUT/pinned" 2>&1 | grep -E "OK|FAIL" | head -3
} 2>&1 | tee "$OUT/result.txt"
