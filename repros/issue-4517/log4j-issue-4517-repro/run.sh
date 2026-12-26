#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <dir with the three log4j jars> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
JAVA_HOME="${JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
JAVAC="${JAVAC_HOME:-$JAVA_HOME}/bin/javac"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*-SNAPSHOT.jar | head -1)
  CORE=$(ls "$J"/log4j-core-*-SNAPSHOT.jar | head -1)
  JTL=$(ls "$J"/log4j-layout-template-json-*-SNAPSHOT.jar | head -1)
else
  L="${2:-$V}"
  R="$HOME/.m2/repository/org/apache/logging/log4j"
  API="$R/log4j-api/$V/log4j-api-$V.jar"; CORE="$R/log4j-core/$V/log4j-core-$V.jar"
  JTL="$R/log4j-layout-template-json/$V/log4j-layout-template-json-$V.jar"
  if [ ! -s "$API" ] || [ ! -s "$CORE" ] || [ ! -s "$JTL" ]; then
    mvn -q -Dlog4j.version="$V" dependency:resolve >/dev/null
  fi
fi
[ -s "$API" ] && [ -s "$CORE" ] && [ -s "$JTL" ] || { echo "no log4j-api, log4j-core and log4j-layout-template-json jars for $V" >&2; exit 2; }
OUT="${OUT_DIR:-$HERE/../output}/$L"; mkdir -p "$OUT"
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/classes-XXXXXX")
CP="$API:$CORE:$JTL"
"$JAVAC" -nowarn -encoding UTF-8 -cp "$CP" -d "$WORK" src/main/java/UdpCase.java
CASES="${CASES:-syslog-mid syslog-ascii syslog-utf8 syslog-sd syslog-sd-escape gelf-off gelf-gzip gelf-gzip-compressible jtl-ecs jtl-ecs-maxlen jtl-ecs-unbounded failover status-default}"
{
  echo "log4j-api: $API"
  echo "log4j-core: $CORE"
  echo "log4j-layout-template-json: $JTL"
  echo "java: $("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
  echo "os: $(uname -sr), net.inet.udp.maxdgram=$(sysctl -n net.inet.udp.maxdgram 2>/dev/null || echo n/a), net.inet.udp.recvspace=$(sysctl -n net.inet.udp.recvspace 2>/dev/null || echo n/a)"
  for c in $CASES; do
    "$JAVA_HOME/bin/java" -Xmx256m -cp "$WORK:$CP" -Dlog4j2.configurationFile="$HERE/src/main/resources/cfg/$c.xml" UdpCase "$c" "$OUT" 2>&1 \
      | grep -vE '^\s+at |^Caused by' | cut -c1-330 | head -40
  done
} > "$OUT/run.txt"
cat "$OUT/run.txt"
