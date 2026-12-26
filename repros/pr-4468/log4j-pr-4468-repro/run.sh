#!/bin/zsh
set -e
cd "$(dirname "$0")"
export JAVA_HOME=$(/usr/libexec/java_home -v 17)
OUT=../output
mkdir -p $OUT
for label in "$@"; do
  python3 -I matrix.py $label | tee $OUT/javac-$label.txt
  { gradle --console=plain -q -PrepoDir=$PWD/target/repo/$label clean printClasspaths compileJava 2>&1 || echo "gradle exit: failed"; } \
    | grep -E 'compileClasspath|runtimeClasspath|warning|error|not found|FAILED|gradle exit|Could not' | cut -c1-600 | head -30 | tee $OUT/gradle-$label.txt
done
