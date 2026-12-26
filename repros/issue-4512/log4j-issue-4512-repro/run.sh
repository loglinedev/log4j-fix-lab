#!/bin/zsh
set -e
V="${1:?usage: run.sh <log4j 2 version> [label] | run.sh head <jar dir> <label> | run.sh log4j1 [1.2.17]   (ONLY=link: load check only, needs no log4j-core jar; VERIFY=on: keep bytecode verification on in sections 3, 5 and 6)}"
cd "$(dirname "$0")"
HERE="$PWD"
M2=$HOME/.m2/repository
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
J8="${J8:-/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home}"
RUNS="${RUNS:-5}"
STRESS_MS="${STRESS_MS:-3000}"
CAP="${CAP:-200000000}"
ONLY="${ONLY:-all}"
G=$M2/org/apache/logging/log4j
NOVERIFY=(-XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote)
BRIDGE=1
if [ "$V" = log4j1 ]; then
  O="${2:-1.2.17}"; L="log4j-$O"; BRIDGE=
  NOCORE=$M2/log4j/log4j/$O/log4j-$O.jar; CORE=
  [ -s "$NOCORE" ] || { echo "no log4j $O jar" >&2; exit 2; }
  NOVERIFY=()
elif [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); BR=$(ls "$J"/log4j-1.2-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
  [ -s "$API" ] && [ -s "$BR" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-1.2-api / log4j-core jars in $J" >&2; exit 2; }
  NOCORE="$API:$BR"
else
  L="${2:-$V}"
  API=$G/log4j-api/$V/log4j-api-$V.jar; BR=$G/log4j-1.2-api/$V/log4j-1.2-api-$V.jar; CORE=$G/log4j-core/$V/log4j-core-$V.jar
  [ -s "$API" ] && [ -s "$BR" ] || { echo "no log4j-api / log4j-1.2-api jars for $V" >&2; exit 2; }
  [ "$ONLY" = link ] || [ -s "$CORE" ] || { echo "no log4j-core jar for $V" >&2; exit 2; }
  NOCORE="$API:$BR"
fi
NVL="${BRIDGE:+, verification off}"
if [ -n "${VERIFY:-}" ]; then NOVERIFY=(); NVL=", default JVM"; fi
C="target/classes-$L"
mkdir -p "$C" "../output/$L"
$JH/bin/javac -nowarn --release 8 -proc:none -cp "$NOCORE" -d "$C" src/main/java/*.java
cp src/main/resources/quiet.xml "$C/"
jvm() {
  local home=$1 cp=$2; shift 2
  perl -e 'alarm shift; exec @ARGV' 60 $home/bin/java -Xmx128m -cp "$C:$cp" "$@" 2>&1 | head -c 200000 | grep -vE '^\s+at java|^\s+at jdk|^\s+at sun|^\s+\.\.\. ' | cut -c1-400 || true
}
series() {
  local title=$1 cp=$2; shift 2
  echo "=== $title"
  local i=1 hit=0 out
  while [ $i -le $RUNS ]; do
    out=$(jvm $JH "$cp" "$@")
    echo "--- run $i of $RUNS"; echo "$out"
    echo "$out" | grep -q 'calls that threw: [1-9]' && hit=$((hit + 1))
    i=$((i + 1))
  done
  echo ">>> $title: $hit failing runs in $RUNS runs"
}
CLASSES=(org.apache.log4j.Level org.apache.log4j.LogManager org.apache.log4j.Hierarchy org.apache.log4j.Category org.apache.log4j.Logger org.apache.log4j.helpers.AppenderAttachableImpl org.apache.log4j.AppenderSkeleton org.apache.log4j.spi.LoggingEvent org.apache.log4j.BasicConfigurator org.apache.log4j.PropertyConfigurator)
{
echo "#### $L · classpath without core: $(echo $NOCORE | tr ':' '\n' | sed 's|.*/||' | tr '\n' ' ')${CORE:+· core: $(basename $CORE)}"
echo "#### $(date '+%Y-%m-%d %H:%M:%S %Z') · RUNS=$RUNS STRESS_MS=$STRESS_MS CAP=$CAP"
echo "=== 0a no log4j-core, Java 17, default JVM: which classes load (Link), then the plain calls (Probe)"
jvm $JH "$NOCORE" Link $CLASSES
jvm $JH "$NOCORE" Probe
echo "=== 0b no log4j-core, Java 8, default JVM"
jvm $J8 "$NOCORE" Link $CLASSES
jvm $J8 "$NOCORE" Probe
if [ -n "$BRIDGE" ]; then
  echo "=== 0c no log4j-core, Java 17, bytecode verification off ($NOVERIFY): Probe"
  jvm $JH "$NOCORE" $NOVERIFY Probe
fi
if [ "$ONLY" != link ]; then
RUNS=1 series "1 reporter's sketch, no log4j-core, default JVM: one thread log.info in a loop, one thread addAppender+removeAllAppenders" "$NOCORE" Repro sketch $STRESS_MS $CAP
if [ -n "$CORE" ]; then
  RUNS=1 series "2 reporter's sketch, with log4j-core (quiet.xml: root INFO to a Null appender)" "$NOCORE:$CORE" -Dlog4j2.configurationFile=$C/quiet.xml Repro sketch $STRESS_MS $CAP
  echo "=== 2b with log4j-core, one thread: add, look up, remove all, look up"
  jvm $JH "$NOCORE:$CORE" -Dlog4j2.configurationFile=$C/quiet.xml Repro seq
fi
echo "=== 3 no log4j-core$NVL: one thread add, look up, remove all, look up; then the deterministic cases (latches, one pass)"
jvm $JH "$NOCORE" $NOVERIFY Repro seq
jvm $JH "$NOCORE" $NOVERIFY Repro det
if [ -n "$CORE" ]; then
  echo "=== 4 deterministic cases, with log4j-core"
  jvm $JH "$NOCORE:$CORE" -Dlog4j2.configurationFile=$C/quiet.xml Repro det
fi
series "5 stress, no log4j-core$NVL, default JIT: one thread callAppenders(event), one thread addAppender+removeAllAppenders" "$NOCORE" $NOVERIFY Repro stress $STRESS_MS $CAP
series "6 stress, no log4j-core$NVL, interpreter only (-Xint)" "$NOCORE" $NOVERIFY -Xint Repro stress $STRESS_MS $CAP
if [ -n "$CORE" ]; then
  RUNS=1 series "7 stress, with log4j-core, default JIT" "$NOCORE:$CORE" -Dlog4j2.configurationFile=$C/quiet.xml Repro stress $STRESS_MS $CAP
fi
fi
} 2>&1 | tee "../output/$L/run.txt"
