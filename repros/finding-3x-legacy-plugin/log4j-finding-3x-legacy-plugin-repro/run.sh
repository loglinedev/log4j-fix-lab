#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]}"
L="${2:-$V}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
rm -rf plugin/target app/target
(cd plugin && mvn -q package) >"$OUT/build.txt" 2>&1 || { echo "plugin build failed, see $OUT/build.txt"; exit 1; }
(cd app && mvn -q -Dcore.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt) >>"$OUT/build.txt" 2>&1 || { echo "app build failed, see $OUT/build.txt"; exit 1; }
CP="app/target/classes:plugin/target/legacy-2x-plugins-1.jar:$(cat app/target/cp.txt)"
check() {
  java -Dlog4j2.configurationFile="cfg/$1.xml" -Dlog4j.configuration.location="cfg/$1.xml" -cp "$CP" Main >"$OUT/$1.txt" 2>&1
  if grep -q -x "$2" "$OUT/$1.txt" && ! grep -q "$3" "$OUT/$1.txt"; then echo "PASS  $4"; else echo "FAIL  $4: $(grep -m1 -E 'ERROR|Exception|Error' "$OUT/$1.txt" | cut -c1-220)"; fi
}
{
  echo "log4j-core $V, plugins compiled against log4j-core 2.26.1, $(java -version 2>&1 | head -1)"
  echo "plugin jar holds: $(unzip -l plugin/target/legacy-2x-plugins-1.jar | grep -o 'META-INF/.*' | tr '\n' ' ')"
  check baseline 'OUT hello' 'NOMATCH' "baseline, no legacy plugin"
  check converter 'OUT HELLO' 'NOMATCH' "pattern converter (%upmsg)"
  check lookup 'OUT lookup-key hello' 'NOMATCH' "lookup (\${fixed:key})"
  check layout 'LAYOUT T1 hello' 'NOMATCH' "layout extending AbstractStringLayout, @PluginFactory"
  check filter 'OUT hello' 'secret line' "filter with a @PluginBuilderFactory builder"
} | tee "$OUT/summary.txt"
exit 0
