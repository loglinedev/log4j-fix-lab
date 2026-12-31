#!/bin/bash
set -euo pipefail
USAGE="usage: [WRAP=<one-at-a-time wrapper>] [JAVA_HOME=<JDK 8 with Nashorn>] reach.sh <dir with log4j-api and log4j-core jars> <label> [iterations] [runs] [setting ...]"
D="${1:?$USAGE}"; L="${2:?$USAGE}"; N="${3:-2000}"; RUNS="${4:-5}"
shift; shift; [ $# -gt 0 ] && shift; [ $# -gt 0 ] && shift
ONLY=("$@")
WRAP="${WRAP:-}"
JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"; JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
D="$(cd "$D" && pwd)"
cd "$(dirname "$0")"
HERE="$PWD"
API="$(ls "$D"/log4j-api-*.jar | head -1)"; CORE="$(ls "$D"/log4j-core-*.jar | head -1)"
OUT="$HERE/../output/reach-$L"; mkdir -p "$OUT" "$HERE/target"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/java/ReachRepro.java "$WORK/"
cd "$WORK"
$WRAP "$JAVAC" -J-Xmx256m -cp "$API:$CORE" ReachRepro.java
SETTINGS=(
  'default-no-converter||%d [%t] %p %c{1.} - %m%n'
  'alwaysWriteExceptions-false|alwaysWriteExceptions="false"|%d [%t] %p %c{1.} - %m%n'
  'xEx||%d [%t] %p %c{1.} - %m%n%xEx'
  'xEx-full||%d [%t] %p %c{1.} - %m%n%xEx{full}'
  'xEx-filters-nashorn-scripts||%d [%t] %p %c{1.} - %m%n%xEx{filters(jdk.nashorn.internal.scripts)}'
  'xEx-short||%d [%t] %p %c{1.} - %m%n%xEx{short}%n'
  'xEx-depth-3||%d [%t] %p %c{1.} - %m%n%xEx{3}%n'
  'xEx-none||%d [%t] %p %c{1.} - %m%n%xEx{none}'
  'xEx-short-message||%d [%t] %p %c{1.} - %m %xEx{short.message}%n'
  'xEx-separator||%d [%t] %p %c{1.} - %m%n%xEx{separator(|)}%n'
  'xEx-suffix||%d [%t] %p %c{1.} - %m%n%xEx{suffix(%p)}'
  'ex||%d [%t] %p %c{1.} - %m%n%ex'
  'rEx||%d [%t] %p %c{1.} - %m%n%rEx'
)
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "jars: $(basename "$API") $(basename "$CORE")"
  echo "sha256: $(shasum -a 256 "$API" | cut -d' ' -f1) $(basename "$API")"
  echo "sha256: $(shasum -a 256 "$CORE" | cut -d' ' -f1) $(basename "$CORE")"
  echo "java: $("$JAVA" -version 2>&1 | head -1)"
  for entry in "${SETTINGS[@]}"; do
    name="${entry%%|*}"; rest="${entry#*|}"; attr="${rest%%|*}"; pattern="${rest#*|}"
    if [ ${#ONLY[@]} -gt 0 ] && [[ ! " ${ONLY[*]} " == *" $name "* ]]; then continue; fi
    mkdir -p "$name"
    cat > "$name/log4j2.xml" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<Configuration status="ERROR">
  <Appenders>
    <File name="FILE" fileName="app.log" append="false">
      <PatternLayout pattern="$pattern" $attr/>
    </File>
  </Appenders>
  <Loggers>
    <Root level="INFO">
      <AppenderRef ref="FILE"/>
    </Root>
  </Loggers>
</Configuration>
XML
    cp "$name/log4j2.xml" "$OUT/$name.log4j2.xml"
    echo "config $name: <PatternLayout pattern=\"$pattern\" $attr/>"
    for run in $(seq 1 "$RUNS"); do
      ( cd "$name" && $WRAP "$JAVA" -Xmx256m -Dlog4j2.configurationFile=log4j2.xml -cp "$API:$CORE:.." ReachRepro "$name" "$N" 2>&1 | head -c 4000 ) || true
    done
    head -c 3000 "$name/app.log" > "$OUT/$name.app-log-head.txt" 2>/dev/null || true
    rm -f "$name/app.log"
  done
} 2>&1 | tee -a "$OUT/result.txt"
