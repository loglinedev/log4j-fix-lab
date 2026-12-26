#!/bin/zsh
set -e
V="${1:?usage: run.sh <log4j version> [label] | run.sh head <jar dir> <label>}"
cd "$(dirname "$0")"
HERE="$PWD"
JV=$HOME/Library/Java/JavaVirtualMachines
typeset -A JH
JH[8]=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
JH[17]=$JV/jbr-17.0.14/Contents/Home
JH[21]=$JV/ms-21.0.12.1/Contents/Home
JH[22]=$JV/temurin-22.0.2/Contents/Home
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
else
  L="${2:-$V}"
  M2=$HOME/.m2/repository/org/apache/logging/log4j
  API=$M2/log4j-api/$V/log4j-api-$V.jar; CORE=$M2/log4j-core/$V/log4j-core-$V.jar
fi
[ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-core jars for $V" >&2; exit 2; }
LIB="$API:$CORE"
mkdir -p target/classes target/slow8 target/slow18 "../output/$L"
${JH[17]}/bin/javac -nowarn --release 8 -cp "$LIB" -d target/classes src/main/java/*.java 2>&1 | grep -v '^warning\|^Note\|^1 warning' || true
cp src/main/resources/*.xml target/classes/
${JH[8]}/bin/javac -nowarn -XDignore.symbol.file -d target/slow8 src/main/java8/*.java 2>&1 | grep -v 'warning\|^ *\^\|sun.net\|^import\|NameService' || true
cp -R src/main/java8res/META-INF target/slow8/
${JH[21]}/bin/javac -nowarn --release 18 -d target/slow18 src/main/java18/*.java
cp -R src/main/java18/META-INF target/slow18/
HOST=$(hostname)
FIFO="$HERE/target/hosts.fifo"
[ -p "$FIFO" ] || mkfifo "$FIFO"
W=""
jvm() {
  local j=$1 d=$2 slow=$3; shift 3
  local cp="target/classes:$LIB" opts=(-Xmx128m -Drepro.delay.ms=$d)
  if [ $slow = yes ]; then
    case $j in
      8) cp="${cp}:target/slow8"; opts+=(-Dsun.net.spi.nameservice.provider.1=slow,repro) ;;
      17) opts+=(-Djdk.net.hosts.file=$FIFO)
          ( while :; do { sleep $((d / 1000.0)); printf '127.0.0.1 %s\n' "$HOST"; } > "$FIFO"; sleep 0.3; done ) 2>/dev/null &
          W=$! ;;
      *) cp="${cp}:target/slow18" ;;
    esac
  fi
  perl -e 'alarm shift; exec @ARGV' 90 ${JH[$j]}/bin/java $opts -cp "$cp" "$@" 2>&1 | head -c 300000 || true
  if [ -n "$W" ]; then kill $W 2>/dev/null || true; wait $W 2>/dev/null || true; W=""; fi
}
short() { grep -vE '^\s+at |^Caused by' | cut -c1-230 | head -${1:-14}; }
C=-Dlog4j2.configurationFile=target/classes
for j in ${=JAVAS:-8 17 21 22}; do
  O="../output/$L/java$j.txt"
  {
  echo "#### $L on java $(${JH[$j]}/bin/java -version 2>&1 | head -1 | grep -oE '"[^"]+"' | tr -d '"')"
  for s in ${=SCENARIOS:-A B C D E F G H}; do
    case $s in
      A) echo "== A reporter's Main, no configuration, no flags, resolver delay 5000 ms"; jvm $j 5000 yes Main | short ;;
      B) echo "== B Repro, no configuration, no flags, delay 1500 ms"; jvm $j 1500 yes Repro | short ;;
      C) echo "== C Repro, -Dlog4j2.debug=true, delay 1500 ms (lines total, then every line naming the host or the resolver)"
         jvm $j 1500 yes -Dlog4j2.debug=true Repro > target/debug-$j.txt; wc -l < target/debug-$j.txt
         grep -n -iE 'hostname|resolver|name service|getLogger' target/debug-$j.txt | cut -c1-230 | head -12 ;;
      D) echo "== D Repro, -Dlog4j2.statusLoggerLevel=WARN, no configuration, delay 1500 ms"; jvm $j 1500 yes -Dlog4j2.statusLoggerLevel=WARN Repro | short ;;
      E) echo "== E Repro, configuration with status=\"WARN\", delay 1500 ms"; jvm $j 1500 yes $C/status-warn.xml Repro | short ;;
      F) echo "== F Repro, configuration with <Property name=\"hostName\">, delay 1500 ms"; jvm $j 1500 yes $C/hostname-property.xml Repro | short ;;
      G) echo "== G Repro reconfigure, status=\"WARN\", Syslog + Rfc5424 + GELF layouts, delay 1500 ms"; jvm $j 1500 yes $C/layouts.xml Repro reconfigure | short 30 ;;
      H) echo "== H control: Repro, no slow resolver, no configuration"; jvm $j 0 no Repro | short ;;
    esac
  done
  } 2>&1 | tee "$O"
done
