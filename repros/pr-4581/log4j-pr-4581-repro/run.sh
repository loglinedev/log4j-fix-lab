#!/bin/bash
set -euo pipefail
USAGE="usage: run.sh <head|revert-strategy|revert-all|del-script-guard|del-visitor-guard|del-exists|del-remove|del-empty|del-close|del-iscomplete|del-tostring|probe|alt-sync|jars> [label]"
ROW="${1:?$USAGE}"
cd "$(dirname "$0")"
HERE="$PWD"
WT="${LOG4J_WT:-$HOME/apache/logging-log4j2}"
MVN1="$HOME/apache/log4j-wt/mvn1"
[ -x "$MVN1" ] || { echo "no $MVN1" >&2; exit 2; }
HEAD_SHA=$(git -C "$WT" rev-parse --short=10 HEAD)
L="${2:-$ROW-$HEAD_SHA}"
OUT="$HERE/../output/$L"
mkdir -p "$OUT"

RD=log4j-core/src/main/java/org/apache/logging/log4j/core/appender/rolling
TD=log4j-core-test/src/test/java/org/apache/logging/log4j/core/appender/rolling
STRAT="$RD/DirectWriteRolloverStrategy.java"
DEL="$RD/action/DeleteAction.java"
PRES="$RD/action/internal/PreservedFile.java"
ISSUE_TEST="$HERE/../../issue-4580/log4j-issue-4580-repro/src/test/java/Issue4580ReproTest.java"

if [ "$ROW" = jars ]; then
  V=$(sed -n 's:.*<revision>\(.*\)</revision>.*:\1:p' "$WT/pom.xml" | head -1)
  API="$WT/log4j-api/target/log4j-api-$V.jar"; CORE="$WT/log4j-core/target/log4j-core-$V.jar"
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "build the head first: no $API or $CORE" >&2; exit 2; }
  mkdir -p "$HERE/target/head-$HEAD_SHA"
  cp "$API" "$CORE" "$HERE/target/head-$HEAD_SHA/"
  ls -l "$HERE/target/head-$HEAD_SHA" | tee "$OUT/result.txt"
  exit 0
fi

P=org.apache.logging.log4j.core.appender.rolling
TESTS="$P.DirectWriteDeleteNextFileTest,$P.Pr4581ScriptGuardTest,$P.Issue4580ReproTest"
for t in RollingAppenderDirectCustomDeleteActionTest RollingAppenderDeleteScriptTest RollingAppenderDeleteScriptFri13thTest \
         RollingAppenderDeleteNestedTest RollingAppenderDeleteAccumulatedSizeTest RollingAppenderDeleteAccumulatedCount1Test \
         RollingAppenderDeleteAccumulatedCount2Test RollingAppenderDeleteMaxDepthTest RollingAppenderDirectWriteTest \
         RollingAppenderDirectCronTest RollingAppenderDirectWriteStartupSizeTest RollingAppenderDirectWriteWithHtmlLayoutTest \
         RollingAppenderDirectWriteWithFilenameTest RollingAppenderDirectWriteWithReconfigureTest RollingAppenderDirectWrite1906Test \
         RollingAppenderDirectWriteTempCompressedFilePatternTest RollingRandomAppenderDirectWriteWithFilenameTest \
         RollingRandomAppenderDirectWriteAndSwitchDirectorTest RollingRandomAppenderDirectWriteTest \
         RollingDirectSizeTimeNewDirectoryTest RollingDirectSize3490Test RollingDirectTimeNewDirectoryTest; do
  TESTS="$TESTS,$P.$t"
done
TESTS="$TESTS,$P.action.DeleteActionTest,$P.action.ScriptConditionTest,$P.action.internal.PreservedFileTest"
[ "$ROW" = probe ] && TESTS="$P.Pr4581NoApiProbeTest"

[ -z "$(git -C "$WT" status --porcelain)" ] || { echo "worktree not clean" >&2; git -C "$WT" status --short >&2; exit 3; }
restore() {
  git -C "$WT" checkout -- "$STRAT" "$DEL" "$PRES"
  rm -f "$WT/$TD/Pr4581ScriptGuardTest.java" "$WT/$TD/Issue4580ReproTest.java" "$WT/$TD/Pr4581NoApiProbeTest.java"
}
trap restore EXIT
cp "$HERE/src/test/java/Pr4581ScriptGuardTest.java" "$WT/$TD/"
cp "$ISSUE_TEST" "$WT/$TD/"
[ "$ROW" = probe ] && cp "$HERE/src/test/java/Pr4581NoApiProbeTest.java" "$WT/$TD/"

edit() {
  perl -0pi -e "$2" "$WT/$1"
  if git -C "$WT" diff --quiet -- "$1"; then echo "edit for $ROW changed nothing" >&2; exit 4; fi
}
case "$ROW" in
  head) ;;
  revert-strategy) git -C "$WT" show "origin/2.x:$STRAT" > "$WT/$STRAT" ;;
  revert-all) git -C "$WT" show "origin/2.x:$STRAT" > "$WT/$STRAT"; git -C "$WT" show "origin/2.x:$DEL" > "$WT/$DEL" ;;
  del-script-guard) edit "$DEL" 's/(protected void delete\(final Path path\) throws IOException \{\n)        if \(isPreserved\(path\)\) \{\n            return;\n        \}\n/$1/' ;;
  del-visitor-guard) edit "$DEL" 's/                if \(!isPreserved\(file\)\) \{\n                    super\.delete\(file\);\n                \}\n/                super.delete(file);\n/' ;;
  del-exists) edit "$PRES" 's/file != null && Files\.exists\(path\) && Files\.exists\(file\) && Files\.isSameFile\(path, file\)/file != null && Files.isSameFile(path, file)/' ;;
  del-remove) edit "$PRES" 's/                    CURRENT\.remove\(\);\n//' ;;
  del-empty) edit "$STRAT" 's/        if \(actions\.isEmpty\(\)\) \{\n            return actions;\n        \}\n//' ;;
  del-close) edit "$PRES" 's/                action\.close\(\);\n//' ;;
  del-iscomplete) edit "$PRES" 's/return super\.isComplete\(\) \|\| action\.isComplete\(\);/return super.isComplete();/' ;;
  del-tostring) edit "$PRES" 's/return action\.toString\(\);/return super.toString();/' ;;
  probe) ;;
  alt-sync)
    git -C "$WT" show "origin/2.x:$STRAT" > "$WT/$STRAT"
    edit "$STRAT" 's/        final Action asyncAction = merge\(compressAction, customActions, stopCustomActionsOnError\);\n        return new RolloverDescriptionImpl\(sourceName, false, null, asyncAction\);/        final Action syncAction =\n                customActions.isEmpty() ? null : new CompositeAction(customActions, stopCustomActionsOnError);\n        return new RolloverDescriptionImpl(sourceName, false, syncAction, compressAction);/'
    grep -q 'new RolloverDescriptionImpl(sourceName, false, syncAction, compressAction)' "$WT/$STRAT" || { echo "alt-sync edit failed" >&2; exit 4; }
    ;;
  *) echo "$USAGE" >&2; exit 2 ;;
esac

{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "row: $ROW"
  echo "worktree: $WT"
  echo "head: $(git -C "$WT" log -1 --format='%h %s')"
  echo "origin/2.x: $(git -C "$WT" rev-parse --short=10 origin/2.x)"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "machine: $(uname -sm) $(sysctl -n machdep.cpu.brand_string 2>/dev/null || true)"
  echo "== git status"
  git -C "$WT" status --short
} > "$OUT/setup.txt"
git -C "$WT" diff > "$OUT/applied.diff"

MARK="$OUT/.build-start"; touch "$MARK"
set +e
( cd "$WT" && "$MVN1" ./mvnw ${CLEAN:-} -pl log4j-core-test -am package -Dtest="$TESTS" \
    -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true \
    -Dspotless.check.skip=true -Dmaven.javadoc.skip=true ) > "$OUT/maven.log" 2>&1
RC=$?
set -e
mkdir -p "$OUT/surefire"; rm -f "$OUT"/surefire/*.txt
find "$WT/log4j-core-test/target/surefire-reports" -name "*.txt" -newer "$MARK" -exec cp {} "$OUT/surefire/" \; 2>/dev/null || true
rm -f "$MARK"
{
  cat "$OUT/setup.txt"
  echo "== maven exit code: $RC"
  grep -E 'BUILD (SUCCESS|FAILURE)' "$OUT/maven.log" | tail -1
  echo "== surefire results"
  for f in "$OUT"/surefire/*.txt; do case "$f" in *-output.txt) ;; *) [ -e "$f" ] && sed -n 4p "$f" ;; esac; done
  echo "== failures"
  grep -E '^\[ERROR\]   |Tests run:.*Fail.*[1-9].*Time|Issue4580:|Pr4581Script:' "$OUT/maven.log" | head -40 || echo "none"
} > "$OUT/result.txt"
sed -n '/== maven exit/,$p' "$OUT/result.txt"
