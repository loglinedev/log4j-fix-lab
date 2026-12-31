#!/bin/bash
set -euo pipefail
V="${1:?usage: reach.sh <released log4j version> [runs]}"
RUNS="${2:-5}"
cd "$(dirname "$0")"
HERE="$PWD"
JAVA_HOME="${JAVA_HOME:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
R="$HOME/.m2/repository/org/apache/logging/log4j"
API="$R/log4j-api/$V/log4j-api-$V.jar"
CORE="$R/log4j-core/$V/log4j-core-$V.jar"
JTL="$R/log4j-layout-template-json/$V/log4j-layout-template-json-$V.jar"
[ -s "$API" ] && [ -s "$CORE" ] && [ -s "$JTL" ] || { echo "no log4j-api, log4j-core and log4j-layout-template-json jars for $V in ~/.m2/repository" >&2; exit 2; }
OUT="${OUT_DIR:-$HERE/../output}/reach-$V"; mkdir -p "$OUT"
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/reach-XXXXXX")
CP="$API:$CORE:$JTL"
"$JAVA_HOME/bin/javac" -nowarn -encoding UTF-8 -cp "$CP" -d "$WORK" src/main/java/ReachCase.java
ALL="syslog-rfc5424|syslog-rfc5424|udp|80000|plain
syslog-bsd|syslog-bsd|udp|80000|plain
syslog-rfc5424-noflush|syslog-rfc5424-noflush|udp|80000|plain
syslog-rfc5424-unbuffered|syslog-rfc5424-unbuffered|udp|80000|plain
syslog-rfc5424-buffer128k|syslog-rfc5424-buffer128k|udp|80000|plain
syslog-rfc5424-throw|syslog-rfc5424-throw|udp|80000|plain
syslog-rfc5424-immediatefail-false|syslog-rfc5424-immediatefail-false|udp|80000|plain
syslog-rfc5424-timeouts|syslog-rfc5424-timeouts|udp|80000|plain
socket-pattern|socket-pattern|udp|80000|plain
socket-gelf-off|socket-gelf-off|udp|80000|plain
socket-gelf-gzip|socket-gelf-gzip|udp|120000|random
socket-jtl-unbounded|socket-jtl-unbounded|udp|80000|plain
syslog-rfc5424-20k|syslog-rfc5424|udp|20000|plain
socket-pattern-maxlen|socket-pattern-maxlen|udp|80000|plain
socket-jtl-default|socket-jtl-default|udp|80000|plain
failover|failover|udp|80000|plain
syslog-rfc5424-tcp|syslog-rfc5424-tcp|tcp|80000|plain"
{
  for j in "$API" "$CORE" "$JTL"; do
    echo "$(basename "$j") sha256 $(shasum -a 256 "$j" | cut -d' ' -f1)"
  done
  echo "java: $("$JAVA_HOME/bin/java" -version 2>&1 | head -1)"
  echo "os: $(uname -sr), net.inet.udp.maxdgram=$(sysctl -n net.inet.udp.maxdgram 2>/dev/null || echo n/a)"
  echo "$ALL" | while IFS='|' read -r name cfg transport chars kind; do
    case " ${CASES:-$name} " in *" $name "*) ;; *) continue ;; esac
    echo "case $name: cfg/reach/$cfg.xml, $transport, message of $chars characters ($kind)"
    for i in $(seq 1 "$RUNS"); do
      "$JAVA_HOME/bin/java" -Xmx256m -cp "$WORK:$CP" -Dlog4j2.configurationFile="$HERE/src/main/resources/cfg/reach/$cfg.xml" \
        ReachCase "$name" "$transport" "$chars" "$kind" "$OUT" "$i" 2>&1 \
        | grep -vE '^\s+at |^Caused by|^\s+\.\.\. ' | cut -c1-600 | head -8 | sed 's/^/  /' || true
    done
  done
} > "$OUT/run.txt"
rm -rf "$WORK"
cat "$OUT/run.txt"
