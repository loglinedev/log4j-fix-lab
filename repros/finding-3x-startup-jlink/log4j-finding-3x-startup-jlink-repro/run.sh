#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
L="${2:-$V}"
RUNS="${RUNS:-15}"
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/$L"; rm -rf "$OUT"; mkdir -p "$OUT"
rm -rf target
mvn -q -Dcore.version="$V" -Dapi.version="$API" package dependency:copy-dependencies -DoutputDirectory=target/lib >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
CP="target/classes:target/lib/*"
cfg() { echo "-Dlog4j2.configurationFile=cfg/$1 -Dlog4j.configuration.location=cfg/$1"; }
MODS=org.apache.logging.log4j.core,org.apache.logging.log4j.layout.template.json
link() { rm -rf "target/$1"; jlink $3 --no-header-files --no-man-pages --module-path "$2" --add-modules "$4" --output "target/$1" >"$OUT/jlink-$1.txt" 2>&1; }
image() {
  if [[ -x "target/$1/bin/java" ]]; then
    echo "  image $1: $(du -sm "target/$1" | cut -f1) MB, JDK modules: $("target/$1/bin/java" --list-modules | grep -E '^(java|jdk)\.' | sed 's/@.*//' | tr '\n' ' ')"
  else
    echo "  image $1: jlink FAILED: $(head -1 "$OUT/jlink-$1.txt")"
  fi
}
logs() {
  if [[ -x "target/$1/bin/java" ]]; then
    "target/$1/bin/java" $(cfg "$2") -cp target/classes HelloBase >"$OUT/run-$1-$2.txt" 2>&1
    if grep -q '^LOGGED INFO' "$OUT/run-$1-$2.txt"; then echo "  image $1, $2: logs"; else echo "  image $1, $2: NO LOG LINE: $(grep -m1 -E 'ERROR|Exception|Error' "$OUT/run-$1-$2.txt" | cut -c1-200)"; fi
  fi
}
{
  echo "log4j-core $V, $(java -version 2>&1 | head -1)"
  echo "start-up: JVM start to after the first log line and shutdown, $RUNS runs, console appender"
  for i in $(seq "$RUNS"); do java -Xshare:auto $(cfg console.xml) -cp "$CP" Hello 2>&1 >/dev/null | grep STARTUP_MS | cut -d' ' -f2; done | sort -n > "$OUT/startup-ms.txt"
  echo "  median $(sed -n "$(( (RUNS + 1) / 2 ))p" "$OUT/startup-ms.txt") ms, min $(head -1 "$OUT/startup-ms.txt") ms, max $(tail -1 "$OUT/startup-ms.txt") ms"
  echo "  classes loaded: $(java -Xlog:class+load $(cfg console.xml) -cp "$CP" Hello 2>/dev/null | grep -c 'source:')"
  echo "jlink:"
  link plain target/lib "" "$MODS"; image plain
  if [[ ! -x target/plain/bin/java ]]; then
    mvn -q dependency:copy -Dartifact=org.jspecify:jspecify:1.0.0 -DoutputDirectory=target/extra >>"$OUT/build.txt" 2>&1
    echo "  retried with org.jspecify:jspecify:1.0.0 added to the module path by hand"
    link plain target/lib:target/extra "" "$MODS"; image plain
  fi
  MP=target/lib; [[ -d target/extra ]] && MP=target/lib:target/extra
  logs plain console.xml
  [[ "$V" == 3.* ]] && logs plain console.json
  link xml "$MP" "" "$MODS,java.xml"; image xml; logs xml console.xml
  link xml-stripped "$MP" "--strip-debug" "$MODS,java.xml"; image xml-stripped; logs xml-stripped console.xml
} | tee "$OUT/result.txt"
exit 0
