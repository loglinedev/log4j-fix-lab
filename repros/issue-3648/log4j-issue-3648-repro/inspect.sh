#!/bin/bash
set -euo pipefail
USAGE="usage: inspect.sh <log4j version> <setting> [seconds]   (after run.sh <version> has fetched the jars)"
V="${1:?$USAGE}"; SETTING="${2:?$USAGE}"; SECONDS_TO_WRITE="${3:-3}"
cd "$(dirname "$0")"
HERE="$PWD"
JARS="$HERE/target/jars/$V"; CLASSES="$HERE/target/classes-$V"
CP="$JARS/log4j-api-$V.jar:$JARS/log4j-core-$V.jar:$JARS/log4j-slf4j-impl-$V.jar:$JARS/slf4j-api-1.7.36.jar"
JAVA="$(/usr/libexec/java_home -v 21)/bin/java"
WORK="$(mktemp -d "$HERE/target/inspect-XXXXXX")"
cd "$WORK"
"$JAVA" -Xmx256m -Dlog4j2.configurationFile="$HERE/src/main/resources/settings/$SETTING.xml" -cp "$CP:$CLASSES" Writer "$SECONDS_TO_WRITE" 2>&1 | head -c 4000
python3 -I "$HERE/inspect.py" log
cd "$HERE"
rm -rf "$WORK"
