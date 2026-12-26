#!/bin/bash
set -euo pipefail
usage="usage: SCRATCH=<dir> run-2x.sh <label> <git ref> [pr]   (pr: apply src/pr4525/pr4525-1410e3fe50.diff; without it the PR's CategoryConcurrencyTest is added alone, as the revert check)"
LABEL="${1:?$usage}"
REF="${2:?$usage}"
MODE="${3:-head}"
SCRATCH="${SCRATCH:?$usage}"
HERE="$(cd "$(dirname "$0")" && pwd)"
CLONE="${CLONE:-$HOME/apache/logging-log4j2}"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
MVN1="${MVN1:-$HOME/apache/log4j-wt/mvn1}"
RUNS="${RUNS:-5}"
STRESS_MS="${STRESS_MS:-3000}"
TEST_MS="${TEST_MS:-5000}"
DIFF="$HERE/src/pr4525/pr4525-1410e3fe50.diff"
OUT="$HERE/../output/$LABEL"
WT="$SCRATCH/wt-4512-$LABEL"
mkdir -p "$OUT"

git -C "$CLONE" worktree add --detach "$WT" "$REF" >/dev/null
trap 'git -C "$CLONE" worktree remove --force "$WT"' EXIT
SHA="$(git -C "$WT" rev-parse --short=10 HEAD)"

if [ "$MODE" = pr ]; then
  git -C "$WT" apply "$DIFF"
else
  git -C "$WT" apply --include='*CategoryConcurrencyTest.java' "$DIFF"
fi
cp "$HERE/src/junit/java/org/apache/log4j/Issue4512RaceTest.java" "$WT/log4j-1.2-api/src/test/java/org/apache/log4j/"

{
  echo "#### $LABEL · ref $REF · $SHA · mode $MODE · $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "#### git status of the worktree:"
  git -C "$WT" status --short
} > "$OUT/run.txt"

(cd "$WT" && JAVA_HOME="$JH" "$MVN1" ./mvnw -B -ntp -o -pl log4j-1.2-api -am test \
  -Dtest='Issue4512RaceTest,CategoryConcurrencyTest' -Dsurefire.failIfNoSpecifiedTests=false \
  -Dmaven.test.failure.ignore=true -Dissue4512.ms="$TEST_MS" \
  -Dspotless.check.skip=true -Dspotbugs.skip=true -Drevapi.skip -Dbnd.baseline.skip=true) > "$OUT/maven.log" 2>&1 || true

REP="$WT/log4j-1.2-api/target/surefire-reports"
cp "$REP"/*Issue4512RaceTest* "$REP"/*CategoryConcurrencyTest* "$OUT/" 2>/dev/null || true
{
  echo "=== JUnit (reactor run, -pl log4j-1.2-api -am test)"
  grep -E 'issue4512:|Tests run:.*in org.apache.log4j|BUILD' "$OUT/maven.log" || true
  grep -hE '<failure message' "$OUT"/TEST-*.xml | cut -c1-300 || true
} >> "$OUT/run.txt"

CP="$WT/log4j-api/target/classes:$WT/log4j-1.2-api/target/classes"
C="$SCRATCH/callrace-$LABEL"
mkdir -p "$C"
"$JH/bin/javac" -nowarn --release 8 -proc:none -cp "$CP" -d "$C" "$HERE/src/race/java/CallRace.java"
jvm() {
  perl -e 'alarm shift; exec @ARGV' 60 "$JH/bin/java" -Xmx128m -cp "$C:$CP" "$@" 2>&1 \
    | grep -vE '^\s+at java|^\s+at jdk|^\s+at sun|^\s+\.\.\. ' | cut -c1-300 || true
}
{
  echo "=== CallRace, no log4j-core, default JVM, 1 s"
  jvm CallRace 1000
  echo "=== CallRace, no log4j-core, -XX:-BytecodeVerificationRemote, $RUNS runs of $STRESS_MS ms"
  hit=0
  for i in $(seq 1 "$RUNS"); do
    r="$(jvm -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote CallRace "$STRESS_MS")"
    echo "--- run $i of $RUNS"
    echo "$r"
    if echo "$r" | grep -q 'callAppenders: [1-9]'; then hit=$((hit + 1)); fi
  done
  echo ">>> CallRace: $hit failing runs in $RUNS runs"
} >> "$OUT/run.txt"
cat "$OUT/run.txt"
