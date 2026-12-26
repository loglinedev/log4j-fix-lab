#!/bin/zsh
set -e
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label> [patched class dir]}"
cd "$(dirname "$0")"
HERE="$PWD"
M2=$HOME/.m2/repository
JH=$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
J8=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
SIDE=2.26.1
PATCH=""
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
  if [ -n "${4:-}" ]; then
    PATCH="$4"
    case "$PATCH" in /*) ;; *) PATCH="$HERE/$PATCH" ;; esac
    [ -d "$PATCH" ] || { echo "no patched class dir $PATCH" >&2; exit 2; }
    PATCH="$PATCH:"
  fi
else
  L="${2:-$V}"
  API=$M2/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar
  CORE=$M2/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-core jars for $V" >&2; exit 2; }
SIDEJARS="$M2/org/apache/logging/log4j/log4j-1.2-api/$SIDE/log4j-1.2-api-$SIDE.jar"
SIDEJARS="$SIDEJARS:$M2/org/apache/logging/log4j/log4j-layout-template-json/$SIDE/log4j-layout-template-json-$SIDE.jar"
SIDEJARS="$SIDEJARS:$M2/org/apache/commons/commons-csv/1.14.1/commons-csv-1.14.1.jar"
SIDEJARS="$SIDEJARS:$M2/commons-io/commons-io/2.20.0/commons-io-2.20.0.jar"
SIDEJARS="$SIDEJARS:$M2/commons-codec/commons-codec/1.19.0/commons-codec-1.19.0.jar"
SIDEJARS="$SIDEJARS:$M2/com/lmax/disruptor/3.4.4/disruptor-3.4.4.jar"
LIB="$API:$CORE:$SIDEJARS"
C="target/classes-$L"
mkdir -p "$C" "../output/$L"
$JH/bin/javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/*.java
cp src/main/resources/*.xml "$C/"
jvm() {
  local home=$1; shift
  perl -e 'alarm shift; exec @ARGV' 60 $home/bin/java -Xmx128m -cp "${PATCH}$C:$LIB" "$@" 2>&1 | head -c 200000 | grep -vE '^\s+at |^\s+\.\.\. ' | cut -c1-260 || true
}
cfg() { echo "-Dlog4j2.configurationFile=$C/$1"; }
{
echo "#### $L · api $(basename $API) · core $(basename $CORE)${PATCH:+ · patched classes first: $PATCH}"
for s in ${=SCENARIOS:-A B C D E F G H}; do
  case $s in
    A) echo "=== A IssueRepro on Java 17: the two statements of issue #4502, no configuration"; jvm $JH IssueRepro ;;
    B) echo "=== B IssueRepro on Java 8"; jvm $J8 IssueRepro ;;
    C) echo "=== C ConfigRepro, event-message.xml, default event factory"; jvm $JH $(cfg event-message.xml) ConfigRepro ;;
    D) echo "=== D ConfigRepro, event-message.xml, -Dlog4j2.enableThreadlocals=false"; jvm $JH $(cfg event-message.xml) -Dlog4j2.enableThreadlocals=false ConfigRepro ;;
    E) echo "=== E ConfigRepro, event-message-property.xml (a property named Message), -Dlog4j2.enableThreadlocals=false"; jvm $JH $(cfg event-message-property.xml) -Dlog4j2.enableThreadlocals=false ConfigRepro ;;
    F) echo "=== F ConfigRepro, routing.xml (Routes pattern \$\${event:Message}), -Dlog4j2.enableThreadlocals=false"; jvm $JH $(cfg routing.xml) -Dlog4j2.enableThreadlocals=false ConfigRepro ;;
    H) echo "=== H ConfigRepro, event-message.xml, all loggers asynchronous (AsyncLoggerContextSelector, disruptor 3.4.4)"; jvm $JH $(cfg event-message.xml) -Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector ConfigRepro ;;
    G) echo "=== G Sweep, sweep.xml: every reader of LogEvent.getMessage() fed a Log4jLogEvent without a message"; jvm $JH $(cfg sweep.xml) Sweep ;;
  esac
done
} 2>&1 | tee "../output/$L/run.txt"
