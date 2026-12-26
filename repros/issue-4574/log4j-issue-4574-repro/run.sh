#!/bin/bash
set -u
L="${1:?usage: run.sh base | pr4576 | pr4579 | revert-pr4576 | revert-pr4579}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output/$L"
CLONE="${CLONE:-$HOME/apache/logging-log4j2}"
BASE="${BASE:-ea152e344e}"
WT="${WT:-${TMPDIR:-/tmp}/log4j-issue-4574-wt-$L}"
TEST_REL=log4j-core-test/src/test/java/org/apache/logging/log4j/core/appender/rolling/Issue4574ReproTest.java
case "$L" in
  base) PATCH=; INCLUDE=; TESTS='Issue4574ReproTest,RollingFileManagerTest' ;;
  pr4576|pr4579) PATCH=$(ls patches/${L}-*.diff); INCLUDE=; TESTS='Issue4574ReproTest,RollingFileManagerTest' ;;
  revert-pr4576|revert-pr4579) PATCH=$(ls patches/${L#revert-}-*.diff); INCLUDE='log4j-core-test/*'; TESTS='RollingFileManagerTest' ;;
  *) echo "unknown label $L" >&2; exit 2 ;;
esac
mkdir -p "$OUT"
git -C "$CLONE" worktree remove --force "$WT" 2>/dev/null
git -C "$CLONE" worktree add --detach "$WT" "$BASE" >/dev/null 2>&1 || { echo "worktree add failed" >&2; exit 2; }
cp src/test/java/org/apache/logging/log4j/core/appender/rolling/Issue4574ReproTest.java "$WT/$TEST_REL"
if [ -n "$PATCH" ]; then
  if [ -n "$INCLUDE" ]; then git -C "$WT" apply --include="$INCLUDE" "$HERE/$PATCH"; else git -C "$WT" apply "$HERE/$PATCH"; fi || { echo "patch failed" >&2; exit 2; }
fi
{
  echo "#### $L · base $(git -C "$WT" rev-parse --short HEAD) · patch ${PATCH:-none}${INCLUDE:+ (only $INCLUDE)} · tests $TESTS"
  echo "#### $(date '+%Y-%m-%d %H:%M:%S %Z') · $(java -version 2>&1 | head -1) · $(uname -sm)"
  git -C "$WT" status --short
} > "$OUT/summary.txt"
( cd "$WT" && ./mvnw -o -Dspotless.skip -Drat.skip -Dspotbugs.skip -Denforcer.skip -Drevapi.skip -Dcyclonedx.skip -Dmaven.javadoc.skip -Dbnd.baseline.skip \
    -pl log4j-core,log4j-core-test test -Dtest="$TESTS" -Dsurefire.failIfNoSpecifiedTests=false ) > "$OUT/mvn.log" 2>&1
echo "mvn exit $?" >> "$OUT/summary.txt"
grep -E '^4574 |Failed to create file after rollover|Tests run:.*-- in org|<<< FAILURE!|ERROR\]   [A-Za-z]|BUILD (SUCCESS|FAILURE)' "$OUT/mvn.log" | grep -v '^\s*at ' | sort -u >> "$OUT/summary.txt"
cp "$WT"/log4j-core-test/target/surefire-reports/*Issue4574ReproTest*.txt "$WT"/log4j-core-test/target/surefire-reports/*RollingFileManagerTest.txt "$OUT/" 2>/dev/null
git -C "$CLONE" worktree remove --force "$WT"
cat "$OUT/summary.txt"
