#!/bin/zsh
set -u
usage="usage: verify-worktree.sh <label> [steps]   steps: any of head revert d1 d2 d3 d4 d5 d6 (default: all)"
LABEL="${1:?$usage}"
shift
STEPS=("$@")
[ ${#STEPS} -eq 0 ] && STEPS=(head revert d1 d2 d3 d4 d5 d6)
HERE="$(cd "$(dirname "$0")" && pwd)"
WT="${WT:-$HOME/apache/log4j-wt/pr4525}"
MVN1="${MVN1:-$HOME/apache/log4j-wt/mvn1}"
OUT="$HERE/../output/$LABEL"
F=log4j-1.2-api/src/main/java/org/apache/log4j/Category.java
T=log4j-1.2-api/src/test/java/org/apache/log4j/Issue4512RaceTest.java
mkdir -p "$OUT"
cd "$WT"
[ -z "$(git status --porcelain)" ] || { echo "worktree not clean" >&2; git status --short >&2; exit 2; }
M=(-B -ntp -pl log4j-1.2-api -am package
   -Dtest=org.apache.log4j.CategoryConcurrencyTest,org.apache.log4j.Issue4512RaceTest
   -Dsurefire.failIfNoSpecifiedTests=false -Dmaven.test.failure.ignore=true
   -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dissue4512.ms=5000)

restore() {
  git checkout -- "$F"
  [ -f "$T" ] && rm "$T"
}
trap restore EXIT

unwrap() {
  python3 -I - "$F" "$1" <<'PYEOF'
import re, sys
path, k = sys.argv[1], int(sys.argv[2])
lines = open(path).read().split("\n")
hits = [i for i, l in enumerate(lines) if re.fullmatch(r"\s+synchronized \(this\) \{", l) and i > 300]
i = hits[k - 1]
ind = lines[i][: len(lines[i]) - len(lines[i].lstrip())]
j = next(n for n in range(i + 1, len(lines)) if lines[n] == ind + "}")
print("unwrap block %d: lines %d-%d of %d new blocks" % (k, i + 1, j + 1, len(hits)))
del lines[j]
del lines[i]
open(path, "w").write("\n".join(lines))
PYEOF
}

run() {
  local name=$1
  cp "$HERE/src/junit/java/org/apache/log4j/Issue4512RaceTest.java" "$T"
  {
    echo "#### $name · $(git rev-parse --short=10 HEAD) · $(date '+%Y-%m-%d %H:%M:%S %Z')"
    git status --short
    git diff --stat
  } > "$OUT/$name.txt"
  "$MVN1" ./mvnw "${M[@]}" > "$OUT/$name.maven.log" 2>&1
  grep -E 'Tests run:.*in org\.apache\.log4j|issue4512:|BUILD|\[ERROR\] (Failures|Errors|Tests|  )|COMPILATION' "$OUT/$name.maven.log" | cut -c1-300 | head -30 >> "$OUT/$name.txt"
  grep -hE '<(failure|error) message' log4j-1.2-api/target/surefire-reports/TEST-*.xml 2>/dev/null | cut -c1-300 >> "$OUT/$name.txt"
  mkdir -p "$OUT/$name-surefire"
  cp log4j-1.2-api/target/surefire-reports/*CategoryConcurrencyTest* log4j-1.2-api/target/surefire-reports/*Issue4512RaceTest* "$OUT/$name-surefire/" 2>/dev/null
  rm "$T"
  cat "$OUT/$name.txt"
}

jars() {
  local dir="$HERE/target/$1"
  mkdir -p "$dir"
  cp log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar log4j-1.2-api/target/log4j-1.2-api-2.27.0-SNAPSHOT.jar "$dir/"
  ls -la "$dir"
}

for s in "${STEPS[@]}"; do
  case "$s" in
    head)
      run head
      jars jars-head-1410e3fe50
      ;;
    revert)
      git show origin/2.x:"$F" > "$F"
      run revert
      jars jars-base-category-ea152e344e
      git checkout -- "$F"
      ;;
    d[1-6])
      unwrap "${s#d}" | tee "$OUT/$s.unwrap.txt"
      run "$s"
      git checkout -- "$F"
      ;;
  esac
done
git status --short
