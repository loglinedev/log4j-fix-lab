#!/bin/zsh
set -e
cd "$(dirname "$0")"
J17=$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
REL=2.26.1
M2=~/.m2/repository/org/apache/logging/log4j
SRC=~/apache/logging-log4j2
typeset -A CP
CP[release-$REL]=$M2/log4j-api/$REL/log4j-api-$REL.jar:$M2/log4j-core/$REL/log4j-core-$REL.jar
CP[pr-head]=$SRC/log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar:$SRC/log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar
mkdir -p ../output target
: > ../output/run.txt
for k in release-$REL pr-head; do
  out=target/classes-$k; rm -rf $out; mkdir -p $out
  $J17/bin/javac -nowarn -cp ${CP[$k]} -d $out src/main/java/DnsLateRepro.java && cp src/main/resources/log4j2.xml $out/
  echo "== $k on java $($J17/bin/java -version 2>&1 | head -1 | grep -oE '"[^"]+"' | tr -d '"')" | tee -a ../output/run.txt
  $J17/bin/java -Djdk.net.hosts.file=$PWD/target/hosts -Djava.security.properties=$PWD/src/main/resources/dns-cache.security \
    -cp $out:${CP[$k]} DnsLateRepro 2>&1 | grep -vE '^\s+at |^Caused by' | cut -c1-200 | tee -a ../output/run.txt
done
