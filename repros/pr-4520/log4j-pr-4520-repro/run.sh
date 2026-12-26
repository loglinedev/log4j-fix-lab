#!/bin/zsh
# usage: run.sh <label> [path ...]
#   label: 2.26.1 | 3.0.0-beta3 (resolved from Maven Central into target/jars/<label>)
#          main-base | head | altB | altC (jars built from the PR worktree, kept in target/jars/<label>)
set -e
cd "$(dirname "$0")"
LABEL=${1:?label}
shift
PATHS=("$@")
(( $#PATHS )) || PATHS=(auto getcontext-uri initialize-location initialize-source initialize-two-uris initialize-builder restart-noarg reconfigure-to-b)
export JAVA_HOME=$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
JARS=target/jars/$LABEL
API=~/.m2/repository/org/apache/logging/log4j/log4j-api/2.26.1/log4j-api-2.26.1.jar
case $LABEL in
  2.*|3.0.0-beta*)
    [ -n "$(print -l $JARS/log4j-core-*.jar(N))" ] || ~/apache/logging-log4j2/mvnw -q -f pom.xml dependency:copy-dependencies -Dlog4j.version=$LABEL -DoutputDirectory=$JARS
    ;;
  *)
    [ -f $JARS/log4j-api-2.26.1.jar ] || cp $API $JARS/
    ;;
esac
[ -n "$(print -l $JARS/log4j-core-*.jar(N))" ] || { echo "no log4j-core jar in $JARS"; exit 2; }
CP=$(ls $JARS/*.jar | tr '\n' ':')
case $LABEL in
  2.*) PROP=log4j2.configurationFile ;;
  *) PROP=log4j.configuration.location ;;
esac
CLASSES=target/classes-$LABEL
mkdir -p $CLASSES
$JAVA_HOME/bin/javac -nowarn -proc:none -cp $CP -d $CLASSES src/main/java/ShutdownRepro.java
OUT=../output/$LABEL
mkdir -p $OUT
A=$PWD/src/main/resources/config-a.xml
B=$PWD/src/main/resources/config-b.xml
(( $# )) && SUM=$OUT/summary-extra.txt || SUM=$OUT/summary.txt
: > $SUM
echo "jars: $(ls $JARS | tr '\n' ' ')" >> $SUM
for p in $PATHS; do
  for mode in record slow; do
    OPTS=()
    case $p in auto|restart-noarg|reconfigure-to-*) OPTS=(-D$PROP=$A) ;; esac
    f=$OUT/$p-$mode.txt
    wall=$(perl -MTime::HiRes=time -e '$t=time; system(@ARGV); printf "%d", (time-$t)*1000' \
      /bin/zsh -c "perl -e 'alarm 40; exec @ARGV' $JAVA_HOME/bin/java $OPTS -cp $CLASSES:$CP ShutdownRepro $p $mode $A $B 2>&1 | grep -vE '^\s+at ' | head -c 20000 > $f")
    line="$p $mode | $(grep -oE 'name=[^ ]+ class=[^ ]+ shutdownTimeoutMillis=[0-9]+' $f | head -1) | $(grep -oE 'STOP timeout=[0-9]+' $f | head -1) | $(grep -oE 'FLUSHED=[a-z]+' $f | head -1) | $(grep -oE 'EXIT_PHASE_MS=[0-9]+' $f | head -1) | jvm_wall_ms=$wall"
    echo $line | tee -a $SUM
  done
done
