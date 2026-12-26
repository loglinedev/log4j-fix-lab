#!/bin/bash
set -euo pipefail
USAGE="usage: run.sh release <log4j version> [label] | run.sh jars <dir with log4j-api and log4j-core jars> <label> | run.sh 2x [label]"
ROW="${1:?$USAGE}"
cd "$(dirname "$0")"
HERE="$PWD"
MVN1="$HOME/apache/log4j-wt/mvn1"

repro_on_jars() {
  local API="$1" CORE="$2" OUT="$3"
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "missing jar: $API or $CORE" >&2; exit 2; }
  mkdir -p "$OUT" "$HERE/target"
  local WORK
  WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
  cp src/main/java/Repro.java "$WORK/"
  {
    echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
    echo "log4j-api: $API"
    echo "log4j-core: $CORE"
    echo "java: $(java -version 2>&1 | head -1)"
    echo "== standalone Repro.java"
    cd "$WORK"
    javac -cp "$API:$CORE" Repro.java
    java -Xmx128m -Dlog4j2.StatusLogger.level=WARN -cp "$API:$CORE:." Repro 2>&1 | head -c 20000 || true
  } 2>&1 | tee "$OUT/result.txt"
}

case "$ROW" in
  release)
    V="${2:?$USAGE}"; L="${3:-$V}"
    R="$HOME/.m2/repository/org/apache/logging/log4j"
    repro_on_jars "$R/log4j-api/$V/log4j-api-$V.jar" "$R/log4j-core/$V/log4j-core-$V.jar" "$HERE/../output/$L"
    ;;
  jars)
    D="${2:?$USAGE}"; L="${3:?$USAGE}"
    repro_on_jars "$(ls "$D"/log4j-api-*.jar | head -1)" "$(ls "$D"/log4j-core-*.jar | head -1)" "$HERE/../output/$L"
    ;;
  2x)
    WT="${LOG4J_WT:?set LOG4J_WT to a log4j 2.x worktree whose origin/2.x is current}"
    [ -x "$MVN1" ] || { echo "no $MVN1" >&2; exit 2; }
    [ -z "$(git -C "$WT" status --porcelain)" ] || { echo "worktree not clean" >&2; exit 3; }
    SHA=$(git -C "$WT" rev-parse --short=10 origin/2.x)
    L="${2:-2x-$SHA}"
    OUT="$HERE/../output/$L"; mkdir -p "$OUT/surefire"; rm -f "$OUT"/surefire/*.txt
    TD=log4j-core-test/src/test/java/org/apache/logging/log4j/core/appender/rolling
    MAIN_FILES=$(git -C "$WT" diff --name-only origin/2.x HEAD -- log4j-core/src/main)
    restore() {
      if [ -n "$MAIN_FILES" ]; then git -C "$WT" checkout -- $MAIN_FILES; fi
      rm -f "$WT/$TD/Issue4580ReproTest.java"
    }
    trap restore EXIT
    for f in $MAIN_FILES; do git -C "$WT" show "origin/2.x:$f" > "$WT/$f"; done
    cp src/test/java/Issue4580ReproTest.java "$WT/$TD/"
    {
      echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
      echo "worktree: $WT ($(git -C "$WT" log -1 --format='%h %s'))"
      echo "main code set to origin/2.x $SHA: ${MAIN_FILES:-none}"
      echo "java: $(java -version 2>&1 | head -1)"
      git -C "$WT" diff --stat
    } > "$OUT/setup.txt"
    set +e
    ( cd "$WT" && "$MVN1" ./mvnw -pl log4j-core-test -am package \
        -Dtest=org.apache.logging.log4j.core.appender.rolling.Issue4580ReproTest \
        -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true \
        -Dspotless.check.skip=true -Dmaven.javadoc.skip=true ) > "$OUT/maven.log" 2>&1
    RC=$?
    set -e
    cp "$WT"/log4j-core-test/target/surefire-reports/*Issue4580ReproTest*.txt "$OUT/surefire/" 2>/dev/null || true
    {
      cat "$OUT/setup.txt"
      echo "== maven exit code: $RC"
      grep -E 'BUILD (SUCCESS|FAILURE)' "$OUT/maven.log" | tail -1
      grep -E 'Issue4580ReproTest|Issue4580:' "$OUT/maven.log" | sort | uniq -c | head -20
    } | tee "$OUT/result.txt"
    ;;
  *) echo "$USAGE" >&2; exit 2 ;;
esac
