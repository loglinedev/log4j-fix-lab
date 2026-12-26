#!/bin/bash
set -euo pipefail
MODE="${1:?usage: run.sh <reload4j | bridge | bridge-compat> [probe ...]}"
shift
cd "$(dirname "$0")"
HERE="$PWD"
APP="$HERE/app"
OUT="$HERE/output/$MODE${JAR_DIR:+-fix}${PATCH_SRC:+-hadoop-patch}"
LOG4J2="${LOG4J2_VERSION:-2.26.1}"
M2="$HOME/.m2/repository"
mkdir -p "$OUT" "$APP/target/classes"

if [ ! -s "$APP/target/cp.txt" ]; then
  (cd "$APP" && mvn -q -B dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null)
  (cd "$APP" && mvn -q -B dependency:get -Dartifact=org.apache.logging.log4j:log4j-slf4j-impl:"$LOG4J2" >/dev/null)
  (cd "$APP" && mvn -q -B dependency:get -Dartifact=org.apache.logging.log4j:log4j-1.2-api:"$LOG4J2" >/dev/null)
  (cd "$APP" && mvn -q -B dependency:get -Dartifact=org.apache.logging.log4j:log4j-core:"$LOG4J2" >/dev/null)
fi
FULL="$(cat "$APP/target/cp.txt")"
L4J="$M2/org/apache/logging/log4j"
javac -nowarn --release 17 -cp "$FULL:$L4J/log4j-api/$LOG4J2/log4j-api-$LOG4J2.jar:$L4J/log4j-core/$LOG4J2/log4j-core-$LOG4J2.jar" -d "$APP/target/classes" "$APP"/src/main/java/repro/*.java
cp "$APP/src/main/resources/log4j.properties" "$APP/target/classes/"
PATCH_CP=""
if [ -n "${PATCH_SRC:-}" ]; then
  mkdir -p "$APP/target/patch-classes"
  find "$APP/target/patch-classes" -name '*.class' -delete
  javac -nowarn --release 8 -cp "$FULL" -d "$APP/target/patch-classes" $PATCH_SRC
  PATCH_CP="$APP/target/patch-classes:"
fi

JVM_ARGS=()
if [ "$MODE" = "reload4j" ]; then
  CP="$FULL"
else
  CP="$(echo "$FULL" | tr ':' '\n' | grep -v -E '/(reload4j|slf4j-reload4j|log4j-(api|core|1\.2-api|slf4j-impl))-[0-9]' | tr '\n' ':')"
  if [ -n "${JAR_DIR:-}" ]; then
    for J in "$JAR_DIR"/*.jar; do
      CP="$CP$J:"
    done
    CP="$CP$M2/org/apache/logging/log4j/log4j-slf4j-impl/$LOG4J2/log4j-slf4j-impl-$LOG4J2.jar:"
  else
    for A in log4j-api log4j-core log4j-1.2-api log4j-slf4j-impl; do
      CP="$CP$M2/org/apache/logging/log4j/$A/$LOG4J2/$A-$LOG4J2.jar:"
    done
  fi
  if [ "$MODE" = "bridge-compat" ]; then
    JVM_ARGS=(-Dlog4j1.compatibility=true)
  fi
fi

PROBES="${*:-level-servlet level-direct test-set-log-level test-log-capturer yarn-container-log-appender yarn-container-rolling-log-appender yarn-warning-error-metrics-appender yarn-adhoc-log-dumper hdfs-async-rfa-appender mapred-tasklog-sync httpfs-configure-and-watch httpfs-configure-properties httpfs-configure-properties-after-start distributedshell-property-helper}"
: > "$OUT/results.txt"
for PROBE in $PROBES; do
  WORK="$APP/target/work/$MODE/$PROBE"
  if [ -d "$WORK" ]; then
    find "$WORK" -type f -delete
  fi
  mkdir -p "$WORK"
  perl -e 'alarm 90; exec @ARGV' java ${JVM_ARGS[@]+"${JVM_ARGS[@]}"} -cp "$PATCH_CP$APP/target/classes:$CP" repro.Probes "$PROBE" "$WORK" > "$OUT/$PROBE.log" 2>&1 || echo "RESULT $PROBE FAIL jvm exit $?" >> "$OUT/$PROBE.log"
  sed -i '' -e "s|$WORK|<work>|g" "$OUT/$PROBE.log"
  grep -h '^RESULT ' "$OUT/$PROBE.log" | tail -1 | tee -a "$OUT/results.txt" || echo "RESULT $PROBE FAIL no result line" | tee -a "$OUT/results.txt"
done
