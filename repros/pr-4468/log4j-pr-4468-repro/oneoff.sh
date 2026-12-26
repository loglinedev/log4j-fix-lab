#!/bin/zsh
cd "$(dirname "$0")"
M2=~/.m2/repository
API=$M2/org/apache/logging/log4j/log4j-api/2.26.1/log4j-api-2.26.1.jar
FIVE=$M2/org/jspecify/jspecify/1.0.1/jspecify-1.0.1.jar:$M2/biz/aQute/bnd/biz.aQute.bnd.annotation/7.4.0/biz.aQute.bnd.annotation-7.4.0.jar:$M2/com/google/errorprone/error_prone_annotations/2.38.0/error_prone_annotations-2.38.0.jar:$M2/org/osgi/org.osgi.annotation.bundle/2.0.0/org.osgi.annotation.bundle-2.0.0.jar:$M2/org/osgi/org.osgi.annotation.versioning/1.1.2/org.osgi.annotation.versioning-1.1.2.jar
J17=$(/usr/libexec/java_home -v 17)
J22=$(/usr/libexec/java_home -v 22)
mkdir -p target/oneoff
for label in "$@"; do
  S=target/stage/$label
  CP=$S/log4j-core-3.0.0-SNAPSHOT.jar:$S/log4j-kit-3.0.0-SNAPSHOT.jar:$S/log4j-plugins-3.0.0-SNAPSHOT.jar:$API
  echo "== $label, no SpotBugs-annotated class referenced, five libraries, JDK 17"
  $J17/bin/javac -Xlint:all -Werror -d target/oneoff -cp $CP:$FIVE src/nospotbugs/Consumer.java 2>&1 | grep -cE 'warning: ' ; echo "javac exit ${pipestatus[1]}"
  echo "== $label, full consumer, five libraries, JDK $($J22/bin/javac -version 2>&1)"
  $J22/bin/javac -Xlint:all -Werror -d target/oneoff -cp $CP:$FIVE src/main/java/Consumer.java 2>&1 | grep -oE 'class file for \S+ not found|[0-9]+ warnings|error: warnings found.*' | sort | uniq -c
done
