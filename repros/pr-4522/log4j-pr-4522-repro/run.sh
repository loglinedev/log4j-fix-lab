#!/bin/zsh
# usage: run.sh <name of a jar directory under target/: 3.0.0-beta3 | main-f8fe2dedd2 | pr4522-head> [h2 version, default 2.4.240] [h2 | hsqldb, default h2]
# One JVM per scenario, one at a time. Output goes to ../output/<label>-<db>-<db version>.txt.
set -e
cd "$(dirname "$0")"
V=${1:?jar directory under target/}; H2=${2:-2.4.240}; DB=${3:-h2}
J17=$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
M2=~/.m2/repository
if [ -d target/$V ]; then
  JARS=$(ls target/$V/*.jar 2>/dev/null | tr '\n' ':')
  [ -n "$JARS" ] || { echo "target/$V is empty: copy the jars there first (see README)"; exit 1; }
  LABEL=$V; [ -f target/$V/SHA ] && LABEL=$V-$(cat target/$V/SHA)
else
  JARS=$M2/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar:$M2/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar:
  LABEL=$V
fi
PROP=log4j.configuration.location
if [ "$DB" = h2 ]; then
  DRIVER=$M2/com/h2database/h2/$H2/h2-$H2.jar; DBV=$H2
else
  DRIVER=$M2/org/hsqldb/hsqldb/2.7.4/hsqldb-2.7.4-jdk8.jar; DBV=2.7.4
fi
for j in ${(s.:.)JARS} $DRIVER; do [ -f $j ] || { echo "missing $j"; exit 1; }; done
CP=$JARS$DRIVER
mkdir -p ../output target/classes
$J17/bin/javac -nowarn -cp $CP -d target/classes src/main/java/ColumnIndexRepro.java
OUT=../output/$LABEL-$DB-$DBV.txt
echo "== log4j $LABEL, $DB $DBV, java $($J17/bin/java -version 2>&1 | head -1 | grep -oE '"[^"]+"' | tr -d '"')" | tee $OUT
for cfg in src/main/resources/*.xml; do
  S=$(basename $cfg .xml)
  if [ "$DB" = h2 ]; then URL="jdbc:h2:mem:$S;DB_CLOSE_DELAY=-1"; else URL="jdbc:hsqldb:mem:$S"; fi
  $J17/bin/java -Xmx256m -D$PROP=$cfg -Drepro.url=$URL -cp target/classes:$CP ColumnIndexRepro $S $URL 2>&1 \
    | grep -E '^(-- |   (log call|row|rows))' | head -12 | cut -c1-260 | tee -a $OUT
done
