#!/usr/bin/env bash
set -euo pipefail
usage="usage: run.sh release <version> | run.sh wt <variant> <label>   (variant: head base nullguard instanceof removeone lean)"
MODE="${1:?$usage}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
WT="${WT:-$HOME/apache/log4j-wt/pr4594}"
MVN1="$HOME/apache/log4j-wt/mvn1"
ADAPTER=log4j-api/src/main/java/org/apache/logging/log4j/spi/AbstractLoggerAdapter.java
J1DIR=log4j-core-test/src/test/java/org/apache/logging/log4j/core/issue4593
T1=org.apache.logging.log4j.spi.LoggerAdapterTest
J1=org.apache.logging.log4j.core.issue4593.Issue4593ReproTest
MVN_FLAGS=(-B -o -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true)

header() {
  echo "#### $1 · $(date '+%Y-%m-%d %H:%M:%S %Z') · $(uname -srm)"
  echo "#### java: $("$JH/bin/java" -version 2>&1 | head -1)"
}

run_main() {
  local api=$1 core=$2 label=$3 c="target/classes-$3"
  [ -s "$api" ] && [ -s "$core" ] || { echo "missing jar: $api $core" >&2; exit 1; }
  mkdir -p "$c" "$OUT/$label"
  {
    header "$label"
    echo "log4j-api: $api"
    echo "log4j-core: $core"
    "$JH/bin/javac" -nowarn --release 8 -cp "$api:$core" -d "$c" src/main/java/*.java
    echo "== M1 reporter's program (CloseLeak): prints whether the closed adapter is still a shutdown listener"
    "$JH/bin/java" -cp "$c:$api:$core" CloseLeak 2>&1 | head -20
    echo "== M2 core LoggerContext, close() and reuse of a shut-down context (CloseLeakCore)"
    "$JH/bin/java" -cp "$c:$api:$core" CloseLeakCore 2>&1 | head -20
  } | tee "$OUT/$label/result.txt"
}

variant() {
  case "$1" in
    head) ;;
    base) git -C "$WT" show origin/2.x:"$ADAPTER" > "$WT/$ADAPTER" ;;
    nullguard) perl -0pi -e 's/if \(listeners != null\) \{/if (true) {/' "$WT/$ADAPTER" ;;
    instanceof) perl -0pi -e 's/(final Set<LoggerContext> contexts.*?)if \(context instanceof LoggerContextShutdownEnabled\) \{/$1if (true) {/s' "$WT/$ADAPTER" ;;
    removeone) perl -0pi -e 's/listeners\.removeIf\(listener -> listener == this\);/listeners.remove(this);/' "$WT/$ADAPTER" ;;
    lean) perl -0pi -e 's/            final Set<LoggerContext> contexts = getLoggerContexts\(\);\n            registry\.clear\(\);\n            for \(final LoggerContext context : contexts\) \{\n                if \(context instanceof LoggerContextShutdownEnabled\) \{\n.*?\n            \}\n/            for (final LoggerContext context : registry.keySet()) {\n                if (context instanceof LoggerContextShutdownEnabled) {\n                    ((LoggerContextShutdownEnabled) context).getListeners().removeIf(listener -> listener == this);\n                }\n            }\n            registry.clear();\n/s' "$WT/$ADAPTER" ;;
    *) echo "$usage" >&2; exit 2 ;;
  esac
}

restore() {
  git -C "$WT" checkout -- "$ADAPTER"
  if [ -f "$WT/$J1DIR/Issue4593ReproTest.java" ]; then
    rm "$WT/$J1DIR/Issue4593ReproTest.java"
    rmdir "$WT/$J1DIR"
  fi
}

case "$MODE" in
  release)
    V="${2:?$usage}"
    run_main "$M2/log4j-api/$V/log4j-api-$V.jar" "$M2/log4j-core/$V/log4j-core-$V.jar" "$V"
    ;;
  wt)
    VAR="${2:?$usage}"; L="${3:?$usage}"
    mkdir -p "$OUT/$L"
    trap restore EXIT
    {
      header "$L"
      echo "worktree $WT at $(git -C "$WT" rev-parse HEAD) on $(git -C "$WT" branch --show-current); origin/2.x $(git -C "$WT" rev-parse origin/2.x)"
      variant "$VAR"
      echo "variant: $VAR"
      git -C "$WT" diff --stat
      git -C "$WT" diff -- "$ADAPTER" | sed -n '1,60p'
      if [ "$VAR" = head ] || [ "$VAR" = base ] || [ "$VAR" = lean ]; then
        mkdir -p "$WT/$J1DIR"
        cp in-tree/Issue4593ReproTest.java "$WT/$J1DIR/"
        echo "== T1 $T1 and J1 $J1: $MVN1 ./mvnw -pl log4j-api-test,log4j-core-test -am package"
        (cd "$WT" && "$MVN1" ./mvnw "${MVN_FLAGS[@]}" -pl log4j-api-test,log4j-core-test -am package -Dtest="$T1,$J1") > "$OUT/$L/maven.log" 2>&1 || true
      else
        echo "== T1 $T1: $MVN1 ./mvnw -pl log4j-api-test -am package"
        (cd "$WT" && "$MVN1" ./mvnw "${MVN_FLAGS[@]}" -pl log4j-api-test -am package -Dtest="$T1") > "$OUT/$L/maven.log" 2>&1 || true
      fi
      grep -E "Tests run:|(LoggerAdapterTest|Issue4593ReproTest)\.[a-zA-Z]+:[0-9]+|BUILD|ERROR\]" "$OUT/$L/maven.log" | cut -c1-300 | head -40 || true
    } | tee "$OUT/$L/junit.txt"
    if [ "$VAR" = head ] || [ "$VAR" = base ] || [ "$VAR" = lean ]; then
      J="$HERE/target/jars-$L"; mkdir -p "$J"
      cp "$(ls "$WT"/log4j-api/target/log4j-api-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
      cp "$(ls "$WT"/log4j-core/target/log4j-core-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
      run_main "$(ls "$J"/log4j-api-*.jar)" "$(ls "$J"/log4j-core-*.jar)" "$L"
    fi
    ;;
  *) echo "$usage" >&2; exit 2 ;;
esac
