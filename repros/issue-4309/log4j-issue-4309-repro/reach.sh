#!/bin/bash
set -euo pipefail
USAGE="usage: [JDK_DNS_CACHE=1 keeps the JDK default name cache] [STACK_FILTER=<egrep pattern of lines to drop>] reach.sh <log4j version in ~/.m2> <cell label> <config name under src/main/resources/reach> [runs] [java -D flags...]"
V="${1:?$USAGE}"; CELL="${2:?$USAGE}"; CONF="${3:?$USAGE}"; RUNS="${4:-5}"
shift 3; [ $# -gt 0 ] && shift
cd "$(dirname "$0")"
HERE="$PWD"
JAVA_HOME="${JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository/org/apache/logging/log4j"
API="$M2/log4j-api/$V/log4j-api-$V.jar"; CORE="$M2/log4j-core/$V/log4j-core-$V.jar"
MVN1="$HOME/apache/log4j-wt/mvn1"
CACHE="-Djava.security.properties=$HERE/src/main/resources/dns-cache.security"
[ -n "${JDK_DNS_CACHE:-}" ] && CACHE="-Drepro.jdkDnsCache=default"
OUT="$HERE/../output/reach-$V/$CELL"; mkdir -p "$OUT" "$HERE/target/classes-$V"
if [ ! -f "$HERE/target/collector.p12" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -alias collector -keyalg RSA -keysize 2048 -validity 30 \
    -dname "CN=collector.test" -ext "SAN=dns:collector.test,dns:localhost,ip:127.0.0.1" \
    -storetype PKCS12 -keystore "$HERE/target/collector.p12" -storepass changeit -keypass changeit >/dev/null 2>&1
fi
"$MVN1" "$JAVA_HOME/bin/javac" -J-Xmx256m -nowarn -cp "$API:$CORE" -d "$HERE/target/classes-$V" src/main/java/ReachRepro.java 2>&1 | head -c 20000
for run in $(seq 1 "$RUNS"); do
  WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
  cp "src/main/resources/reach/$CONF.xml" "$WORK/log4j2.xml"
  {
    echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
    echo "jars: $(basename "$API") $(shasum -a 256 "$API" | cut -d' ' -f1) · $(basename "$CORE") $(shasum -a 256 "$CORE" | cut -d' ' -f1)"
    echo "java: $("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
    echo "config: reach/$CONF.xml · name cache: ${CACHE##*[/=]} · flags: $*"
    "$MVN1" "$JAVA_HOME/bin/java" -Xmx256m \
      -Djdk.net.hosts.file="$WORK/hosts" \
      "$CACHE" \
      -Dlog4j.configurationFile="$WORK/log4j2.xml" \
      -Drepro.fallbackFile="$WORK/fallback.log" \
      -Drepro.resultFile="$WORK/result.txt" \
      -Drepro.keyStore="$HERE/target/collector.p12" \
      "$@" -cp "$HERE/target/classes-$V:$API:$CORE" ReachRepro 2>&1 \
      | grep -vE "${STACK_FILTER-^[[:space:]]+at |^[[:space:]]+\.\.\. [0-9]+ more}" | cut -c1-240 | sed "s|$HOME|~|g" | head -c 20000 || true
    echo
    echo "-- result file written by the driver"
    head -c 2000 "$WORK/result.txt" 2>/dev/null || echo "no result file"
  } > "$OUT/run-$run.txt" 2>&1
  rm -rf "$WORK"
  echo "$CELL run $run: $(grep -E '^RESULT' "$OUT/run-$run.txt" | tail -1 | grep . || echo 'no RESULT line')"
done
