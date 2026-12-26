#!/bin/zsh
set -e
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
M2=$HOME/.m2/repository
JH=$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
J8=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
else
  L="${2:-$V}"
  API=$M2/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar
  CORE=$M2/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-core jars for $V" >&2; exit 2; }
LIB="$API:$CORE"
C="target/classes-$L"
mkdir -p "$C" "../output/$L"
$JH/bin/javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/*.java
cp src/main/resources/*.xml "$C/"
jvm() {
  local home=$1; shift
  perl -e 'alarm shift; exec @ARGV' 60 $home/bin/java -Xmx128m -cp "$C:$LIB" "$@" 2>&1 | head -c 200000 | grep -vE '^\s+at |^\s+\.\.\. ' | cut -c1-260 || true
}
{
echo "#### $L · api $(basename $API) · core $(basename $CORE)"
echo "=== 1 IssueRepro on Java 17: the two statements of issue #4502, no configuration"
jvm $JH IssueRepro
echo "=== 2 IssueRepro on Java 8"
jvm $J8 IssueRepro
echo "=== 3 minimal case with a configuration: ConfigRepro, event-message.xml, -Dlog4j2.enableThreadlocals=false"
jvm $JH -Dlog4j2.configurationFile=$C/event-message.xml -Dlog4j2.enableThreadlocals=false ConfigRepro
} 2>&1 | tee "../output/$L/run.txt"
