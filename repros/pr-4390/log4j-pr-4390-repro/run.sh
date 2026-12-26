#!/bin/zsh
set -u
V="${1:-2.26.1}"
HERE="${0:A:h}"
OUT="${HERE:h}/output"
mkdir -p "$OUT"
cd "$HERE"
for S in runtime test; do
  LOG="$OUT/maven-$V-bridge-scope-$S.txt"
  {
    echo "== log4j $V, log4j-slf4j2-impl scope $S"
    echo "== test run"
    mvn -B -Dlog4j.version="$V" -Dbridge.scope="$S" clean test 2>&1 | grep -E 'Tests run:|written by Log4j Core|ERROR|BUILD|SLF4J' | head -20
    echo "== dependency:tree -Dscope=runtime (what a consumer of the library gets at run time)"
    mvn -B -Dlog4j.version="$V" -Dbridge.scope="$S" dependency:tree -Dscope=runtime 2>&1 | grep -E '^\[INFO\] (example|[+\\| -])' | head -30
    echo "== dependency:tree -Dscope=test"
    mvn -B -Dlog4j.version="$V" -Dbridge.scope="$S" dependency:tree -Dscope=test 2>&1 | grep -E '^\[INFO\] (example|[+\\| -])' | grep -E 'example|log4j|slf4j' | head -30
  } > "$LOG"
  cat "$LOG"
done
if [ "${GRADLE:-0}" = "1" ]; then
  cd "$HERE/gradle-check"
  for C in runtimeOnly testRuntimeOnly; do
    LOG="$OUT/gradle-$V-$C.txt"
    {
      echo "== log4j $V, bridge declared as $C"
      for K in runtimeClasspath testRuntimeClasspath; do
        echo "== $K"
        gradle --no-daemon -q -Dorg.gradle.jvmargs=-Xmx512m -Plog4jVersion="$V" -PbridgeConfiguration="$C" dependencies --configuration "$K" 2>&1 | grep -E 'log4j|slf4j|No dependencies|FAILED|rror' | head -20
      done
      echo "== published pom"
      gradle --no-daemon -q -Dorg.gradle.jvmargs=-Xmx512m -Plog4jVersion="$V" -PbridgeConfiguration="$C" generatePomFileForMavenPublication 2>&1 | head -10
      grep -B2 -A3 -E 'log4j-slf4j2-impl|log4j-core' build/publications/maven/pom-default.xml | head -30
    } > "$LOG"
    cat "$LOG"
  done
fi
