#!/usr/bin/env bash
set -euo pipefail
usage="usage: run.sh release <version> | run.sh wt <variant> <label>   (variant: head base nobase norraf noguard scoped pr4579)"
MODE="${1:?$usage}"
cd "$(dirname "$0")"
HERE="$PWD"
OUT="$HERE/../output"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
WT="${WT:-$HOME/apache/log4j-wt/pr4576}"
MVN1="$HOME/apache/log4j-wt/mvn1"
OSM=log4j-core/src/main/java/org/apache/logging/log4j/core/appender/OutputStreamManager.java
RRAF=log4j-core/src/main/java/org/apache/logging/log4j/core/appender/rolling/RollingRandomAccessFileManager.java
RFM=log4j-core/src/main/java/org/apache/logging/log4j/core/appender/rolling/RollingFileManager.java
TDIR=log4j-core-test/src/test/java/org/apache/logging/log4j/core/appender/rolling
NEWTEST=RollingRandomAccessFileManagerReopenTest.java
P=org.apache.logging.log4j.core
TESTS="$P.appender.rolling.RollingFileManagerTest,$P.appender.rolling.RollingRandomAccessFileManagerReopenTest,$P.appender.rolling.RollingRandomAccessFileManagerTest,$P.appender.rolling.RollingRandomAccessFileAppenderCreateOnDemandTest,$P.appender.rolling.RollingAppenderSizeTest,$P.appender.rolling.RollingAppenderDirectWriteTest,$P.appender.OutputStreamManagerTest,$P.appender.OutputStreamAppenderTest,$P.appender.ConsoleAppenderTest,$P.appender.FileAppenderTest,$P.appender.SocketAppenderTest,$P.appender.SocketAppenderReconnectTest,$P.appender.TlsSocketAppenderTest,$P.net.TcpSocketManagerTest"
MVN_FLAGS=(-B -o -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true)
SCENARIOS="R1-RollingFile-control R1-RollingFile-failure R2-RollingRandomAccessFile-control R2-RollingRandomAccessFile-failure S1-File S2-RollingFile S3-RollingRandomAccessFile S4-OutputStream S5-Console S6-SocketTcp"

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
    "$JH/bin/javac" -nowarn --release 11 -cp "$api:$core" -d "$c" src/main/java/*.java
    for s in $SCENARIOS; do
      echo "== $s"
      "$JH/bin/java" -cp "$c:$api:$core" Repro "$s" 2>&1 | grep -vE "^\s+at |^\s+\.\.\. [0-9]+ more|^$" | awk '/^(STEP|RESULT)/{print; next} n<10{print; n++}' || true
    done
  } | tee "$OUT/$label/result.txt"
}

variant() {
  case "$1" in
    head) ;;
    base) git -C "$WT" show origin/2.x:"$OSM" > "$WT/$OSM"; git -C "$WT" show origin/2.x:"$RRAF" > "$WT/$RRAF" ;;
    nobase) git -C "$WT" show origin/2.x:"$OSM" > "$WT/$OSM" ;;
    norraf) git -C "$WT" show origin/2.x:"$RRAF" > "$WT/$RRAF" ;;
    scoped)
      git -C "$WT" show origin/2.x:"$OSM" > "$WT/$OSM"; git -C "$WT" show origin/2.x:"$RRAF" > "$WT/$RRAF"
      perl -0pi -e 's/    protected void createFileAfterRollover\(\) throws IOException \{\n        setOutputStream\(createOutputStream\(\)\);\n    \}/    protected void createFileAfterRollover() throws IOException {\n        try {\n            setOutputStream(createOutputStream());\n        } catch (final IOException e) {\n            setOutputStream(null);\n            throw e;\n        }\n    }/' "$WT/$RFM"
      perl -0pi -e 's/        FileUtils\.makeParentDirs\(file\);\n        createFileAfterRollover\(fileName\);\n/        FileUtils.makeParentDirs(file);\n        try {\n            createFileAfterRollover(fileName);\n        } catch (final IOException e) {\n            randomAccessFile = null;\n            throw e;\n        }\n/' "$WT/$RRAF"
      ;;
    pr4579)
      git -C "$WT" show origin/2.x:"$OSM" > "$WT/$OSM"; git -C "$WT" show origin/2.x:"$RRAF" > "$WT/$RRAF"
      git -C "$WT" apply --include="$RFM" "$HERE/patches/pr4579-3caa7e8f63.diff"
      ;;
    noguard) perl -0pi -e 's/            if \(outputStream == stream\) \{\n                outputStream = null;\n            \}\n/            outputStream = null;\n/' "$WT/$OSM" ;;
    *) echo "$usage" >&2; exit 2 ;;
  esac
}

restore() {
  git -C "$WT" checkout -- "$OSM" "$RRAF" "$RFM"
  if [ -f "$WT/$TDIR/$NEWTEST" ]; then
    rm "$WT/$TDIR/$NEWTEST"
  fi
  git -C "$WT" status --short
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
      cp "in-tree/$NEWTEST" "$WT/$TDIR/"
      git -C "$WT" diff -- "$OSM" "$RRAF" "$RFM" | sed -n '1,60p'
      echo "== $MVN1 ./mvnw ${MVN_FLAGS[*]} -pl log4j-core-test -am package -Dtest=<14 classes>"
      (cd "$WT" && "$MVN1" ./mvnw "${MVN_FLAGS[@]}" -pl log4j-core-test -am package -Dtest="$TESTS") > "$OUT/$L/maven.log" 2>&1 || true
      grep -E "Tests run:|[A-Za-z]+Test\.[a-zA-Z]+:[0-9]+|BUILD|ERROR\]" "$OUT/$L/maven.log" | grep -v 'Tests run: 0' | cut -c1-260 | head -60 || true
    } | tee "$OUT/$L/junit.txt"
    case "$VAR" in head|base|scoped|pr4579) true;; *) false;; esac && {
      J="$HERE/target/jars-$L"; mkdir -p "$J"
      cp "$(ls "$WT"/log4j-api/target/log4j-api-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
      cp "$(ls "$WT"/log4j-core/target/log4j-core-*.jar | grep -vE 'sources|tests|javadoc' | head -1)" "$J/"
      run_main "$(ls "$J"/log4j-api-*.jar)" "$(ls "$J"/log4j-core-*.jar)" "$L"
    } || true
    ;;
  *) echo "$usage" >&2; exit 2 ;;
esac
