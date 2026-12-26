#!/bin/bash
set -uo pipefail
REF="${1:?usage: suite.sh <origin/2.x | origin/main | sha> <grep | stock | removed>   (env CLONE, WT_ROOT)}"
MODE="${2:?mode: grep | stock | removed}"
CLONE="${CLONE:-$HOME/apache/logging-log4j2}"
WT_ROOT="${WT_ROOT:-${TMPDIR:-/tmp}}"
F=log4j-core/src/main/java/org/apache/logging/log4j/core/appender/rolling/CronTriggeringPolicy.java
TESTS='CronTriggeringPolicy*,RollingAppender*Cron*'
cd "$(dirname "$0")"
SHA=$(git -C "$CLONE" rev-parse --short=10 "$REF") || exit 1
NAME=$(echo "$REF" | tr '/' '-')
LABEL="$NAME-$SHA"
[ "$MODE" = grep ] || LABEL="$LABEL-suite-$MODE"
OUT="../output/$LABEL"
RUN="$OUT/$(date -u +%Y%m%dT%H%M%SZ)"
mkdir -p "$RUN"
R="$OUT/result.txt"
{
  echo "ref=$REF sha=$SHA mode=$MODE run=$(basename "$RUN") clone=$CLONE"
  git -C "$CLONE" grep -n lastRollDate "$SHA" -- "$F" | tee "$RUN/git-grep.txt"
  echo "grep: lines=$(wc -l < "$RUN/git-grep.txt" | tr -d ' ') reads=$(grep -v -e 'private volatile Date lastRollDate;' -e 'lastRollDate = ' "$RUN/git-grep.txt" | wc -l | tr -d ' ')"
  if [ "$MODE" = grep ]; then exit 0; fi
  WT="$WT_ROOT/wt-4483-$SHA-$MODE"
  git -C "$CLONE" worktree add -q --detach "$WT" "$SHA" || exit 1
  if [ "$MODE" = removed ]; then
    python3 -I src/main/python/remove_field.py "$WT/$F" "$WT/$F.new" all-writes && mv "$WT/$F.new" "$WT/$F"
    git -C "$WT" diff > "$RUN/removed.diff"
    echo "removed: $(grep -c '^-[^-]' "$RUN/removed.diff") lines; lastRollDate left in source: $(grep -c lastRollDate "$WT/$F")"
  fi
  (cd "$WT" && ./mvnw -q -pl log4j-core-test -am -Dtest="$TESTS" -Dsurefire.failIfNoSpecifiedTests=false test) > "$RUN/mvn.log" 2>&1
  echo "mvn exit=$?"
  mkdir -p "$RUN/surefire-reports"
  cp "$WT"/log4j-core-test/target/surefire-reports/*Cron*.txt "$WT"/log4j-core-test/target/surefire-reports/TEST-*Cron*.xml "$RUN/surefire-reports/" 2>/dev/null
  git -C "$CLONE" worktree remove --force "$WT" && echo "worktree removed: $WT"
  grep -h "Tests run" "$RUN"/surefire-reports/*.txt | sed 's/, Time elapsed: [0-9.]* s//'
  awk -F'[ ,]+' '/Tests run/{t+=$3;f+=$5;e+=$7;s+=$9} END{print "TOTAL tests="t" failures="f" errors="e" skipped="s}' "$RUN"/surefire-reports/*.txt
} 2>&1 | tee "$R"
