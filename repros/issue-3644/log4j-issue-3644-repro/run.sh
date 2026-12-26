#!/bin/zsh
set -e
cd "$(dirname "$0")"
V=${1:-2.26.1}
M2=~/.m2/repository/org/apache/logging/log4j/log4j-core
if [ "$V" = head ]; then
  JAR=$(ls target/head/log4j-core-*.jar | head -1)
  SRC=target/head/sources
  LABEL=${2:-pr-4503-head}
else
  D=$M2/$V
  [ -f target/release-$V/log4j-core-$V-sources.jar ] && D=target/release-$V
  JAR=$D/log4j-core-$V.jar
  SRC=$D/log4j-core-$V-sources.jar
  LABEL=release-$V
  [ -f $JAR ] || { echo "missing $JAR: mvn dependency:get -Dartifact=org.apache.logging.log4j:log4j-core:$V"; exit 1; }
  [ -f $SRC ] || { echo "missing $SRC: mvn dependency:get -Dartifact=org.apache.logging.log4j:log4j-core:$V:jar:sources"; exit 1; }
fi
[ -f "$JAR" ] || { echo "no head jar under target/head, see README"; exit 1; }
mkdir -p ../output
java src/main/java/AttributionCheck.java $LABEL $JAR $SRC | tee ../output/$LABEL.txt
unzip -p $JAR META-INF/NOTICE > ../output/$LABEL-NOTICE.txt
