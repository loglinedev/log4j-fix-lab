#!/usr/bin/env bash
set -euo pipefail
usage="usage: run.sh release <version> [label] | run.sh tree <git ref> <label> [pr number] | [KEEP_FIX=1] run.sh prtests <git ref> <pr number> <label>"
MODE="${1:?$usage}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
CLONE="${CLONE:-$HOME/apache/logging-log4j2}"
SCRATCH="${SCRATCH:-${TMPDIR:-/tmp}/issue-4593}"
MVN_FLAGS=(-B -o -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.skip -Dspotbugs.skip -Drevapi.skip -Dbnd.baseline.skip -Dmaven.javadoc.skip -Denforcer.skip -Dxml.skip -DskipITs)
ADAPTER=log4j-api/src/main/java/org/apache/logging/log4j/spi/AbstractLoggerAdapter.java

header() {
  echo "#### $1 · $(date '+%Y-%m-%d %H:%M:%S %Z') · $(uname -srm)"
  echo "#### java: $("$JH/bin/java" -version 2>&1 | head -1)"
}

run_main() {
  local api=$1 core=$2 label=$3 c="target/classes-$3"
  mkdir -p "$c" "$OUT/$label"
  {
    header "$label"
    echo "log4j-api: $api"
    echo "log4j-core: $core"
    "$JH/bin/javac" -nowarn --release 8 -cp "$api:$core" -d "$c" src/main/java/*.java
    echo "== M1 reporter's program (CloseLeak): prints whether the closed adapter is still a shutdown listener"
    "$JH/bin/java" -cp "$c:$api:$core" CloseLeak 2>&1
    echo "== M2 core LoggerContext, close() and reuse of a shut-down context (CloseLeakCore)"
    "$JH/bin/java" -cp "$c:$api:$core" CloseLeakCore 2>&1
  } | tee "$OUT/$label/result.txt"
}

worktree() {
  local ref=$1 label=$2 wt="$SCRATCH/wt-$2"
  mkdir -p "$SCRATCH"
  git -C "$CLONE" worktree remove --force "$wt" 2>/dev/null || true
  git -C "$CLONE" worktree add -q --detach "$wt" "$ref"
  echo "$wt"
}

apply_pr() {
  local wt=$1 pr=$2
  gh pr diff "$pr" -R apache/logging-log4j2 > "$SCRATCH/pr$pr.diff"
  git -C "$wt" apply "$SCRATCH/pr$pr.diff"
  echo "applied PR #$pr head $(gh pr view "$pr" -R apache/logging-log4j2 --json headRefOid --jq .headRefOid)"
}

case "$MODE" in
  release)
    V="${2:?$usage}"
    run_main "$M2/log4j-api/$V/log4j-api-$V.jar" "$M2/log4j-core/$V/log4j-core-$V.jar" "${3:-$V}"
    ;;
  tree)
    REF="${2:?$usage}"; L="${3:?$usage}"; PR="${4:-}"
    WT=$(worktree "$REF" "$L")
    mkdir -p "$OUT/$L"
    {
      header "$L"
      echo "worktree $WT at $(git -C "$WT" rev-parse HEAD)"
      [ -z "$PR" ] || apply_pr "$WT" "$PR"
      git -C "$WT" status --short
      mkdir -p "$WT/log4j-core-test/src/test/java/org/apache/logging/log4j/core/issue4593"
      cp in-tree/Issue4593ReproTest.java "$WT/log4j-core-test/src/test/java/org/apache/logging/log4j/core/issue4593/"
      echo "== J1 JUnit Issue4593ReproTest in log4j-core-test (reactor build, no install)"
      (cd "$WT" && ./mvnw "${MVN_FLAGS[@]}" -pl log4j-core-test -am verify -Dtest=Issue4593ReproTest) > "$OUT/$L/maven.log" 2>&1 || true
      grep -E "Tests run:|Issue4593ReproTest\.[a-zA-Z]+:[0-9]+|AssertionFailedError|BUILD" "$OUT/$L/maven.log" || true
    } | tee "$OUT/$L/junit.txt"
    J="$HERE/target/jars-$L"; mkdir -p "$J"
    cp "$(ls "$WT"/log4j-api/target/log4j-api-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
    cp "$(ls "$WT"/log4j-core/target/log4j-core-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
    run_main "$(ls "$J"/log4j-api-*.jar)" "$(ls "$J"/log4j-core-*.jar)" "$L"
    git -C "$CLONE" worktree remove --force "$WT"
    ;;
  prtests)
    REF="${2:?$usage}"; PR="${3:?$usage}"; L="${4:?$usage}"
    WT=$(worktree "$REF" "$L")
    mkdir -p "$OUT/$L"
    {
      header "$L"
      echo "worktree $WT at $(git -C "$WT" rev-parse HEAD)"
      apply_pr "$WT" "$PR"
      if [ -z "${KEEP_FIX:-}" ]; then
        git -C "$WT" checkout -- "$ADAPTER"
        echo "main code restored to base: $ADAPTER; the PR's tests stay"
      else
        echo "KEEP_FIX=1: PR main code kept"
      fi
      git -C "$WT" status --short
      if [ -n "${KEEP_FIX:-}" ]; then echo "== T1 LoggerAdapterTest (PR tests) with the PR main code"; else echo "== T1 LoggerAdapterTest (PR tests) against base main code"; fi
      (cd "$WT" && ./mvnw "${MVN_FLAGS[@]}" -pl log4j-api-test -am verify -Dtest=LoggerAdapterTest) > "$OUT/$L/maven.log" 2>&1 || true
      grep -E "Tests run:|LoggerAdapterTest\.[a-zA-Z]+:[0-9]+|BUILD" "$OUT/$L/maven.log" | cut -c1-300 || true
    } | tee "$OUT/$L/prtests.txt"
    git -C "$CLONE" worktree remove --force "$WT"
    ;;
  *) echo "$usage" >&2; exit 2 ;;
esac
