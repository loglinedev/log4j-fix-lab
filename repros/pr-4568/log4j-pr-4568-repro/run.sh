#!/bin/sh
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
OUT="$HERE/../output"
CLONE=${CLONE:-$HOME/apache/logging-log4j2}
REPO=${REPO:?set REPO to an empty local repository directory}
MVN3=${MVN3:?set MVN3 to a Maven 3.9 mvn binary}
(cd "$CLONE" && ./mvnw -pl log4j-bom,log4j-api -am install -DskipTests -Dmaven.repo.local="$REPO" 2>&1 | grep -E 'ERROR|BUILD|Installing .*\.(pom|module)' | tail -30) > "$OUT/head-install.txt"
"$MVN3" -q -f "$HERE/pom.xml" -Dmaven.repo.local="$REPO" -Dlog4j.version=2.27.0-SNAPSHOT dependency:tree -DoutputFile="$OUT/head-maven3-tree.txt" > "$OUT/head-maven3.log" 2>&1 || echo "maven3 on head: FAILED" >> "$OUT/head-maven3.log"
"$MVN3" -q -f "$HERE/pom.xml" -Dmaven.repo.local="$REPO" -Dlog4j.version=2.26.1 dependency:tree -DoutputFile="$OUT/release-maven3-tree.txt" > "$OUT/release-maven3.log" 2>&1 || echo "maven3 on release: FAILED" >> "$OUT/release-maven3.log"
