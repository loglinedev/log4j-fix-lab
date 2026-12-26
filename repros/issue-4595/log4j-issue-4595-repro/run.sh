#!/bin/bash
set -euo pipefail
V="${1:?usage: run.sh <log4j version> [label]}"
L="${2:-$V}"
cd "$(dirname "$0")"
HERE="$PWD"
R="$HOME/.m2/repository/org/apache/logging/log4j"
ARTS="log4j-api log4j-core log4j-layout-template-json"
for a in $ARTS; do
  if [ ! -s "$R/$a/$V/$a-$V.jar" ]; then
    mvn -q -Dlog4j.version="$V" dependency:resolve >/dev/null
    break
  fi
done
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
mkdir -p "$WORK/lib" "$WORK/out"
for a in $ARTS; do
  J="$R/$a/$V/$a-$V.jar"
  [ -s "$J" ] || { echo "missing $J" >&2; exit 2; }
  cp "$J" "$WORK/lib/"
done
OUT="$HERE/../output/$L"; mkdir -p "$OUT"
cp -R src "$WORK/"
{
  echo "log4j version: $V"
  echo "jars: $(ls "$WORK/lib" | tr '\n' ' ')"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "machine: $(uname -sm)"
  echo "run: $(date -u +%Y-%m-%dT%H:%M:%SZ)"
  cd "$WORK"
  echo "== compile: javac -d out --module-path lib src/main/java/module-info.java src/main/java/example/Main.java"
  javac -d out --module-path lib src/main/java/module-info.java src/main/java/example/Main.java
  cp src/main/resources/log4j2.xml out/
  echo "== M1 module path alone: java --module-path lib:out -m example/example.Main"
  java --module-path lib:out -m example/example.Main 2>&1 || true
  echo "== M2 module path + root module: java --module-path lib:out --add-modules org.apache.logging.log4j.layout.template.json -m example/example.Main"
  java --module-path lib:out --add-modules org.apache.logging.log4j.layout.template.json -m example/example.Main 2>&1 || true
  echo "== C1 class path: java -cp 'lib/*:out' example.Main"
  java -cp 'lib/*:out' example.Main 2>&1 || true
} 2>&1 | tee "$OUT/result.txt"
{
  cd "$WORK"
  echo "== java --module-path lib:out --show-module-resolution -m example/example.Main (log4j lines)"
  java --module-path lib:out --show-module-resolution -m example/example.Main 2>&1 | grep -E "log4j" || true
  for j in lib/*.jar; do
    echo "== jar --describe-module --file $j"
    jar --describe-module --file "$j"
  done
} > "$OUT/modules.txt" 2>&1
echo "wrote $OUT/result.txt and $OUT/modules.txt"
