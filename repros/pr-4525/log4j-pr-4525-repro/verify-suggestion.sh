#!/bin/zsh
set -u
usage="usage: verify-suggestion.sh <label> [block to unwrap, 1-6]"
LABEL="${1:?$usage}"
BLOCK="${2:-}"
HERE="$(cd "$(dirname "$0")" && pwd)"
WT="${WT:-$HOME/apache/log4j-wt/pr4525}"
MVN1="${MVN1:-$HOME/apache/log4j-wt/mvn1}"
OUT="$HERE/../output/$LABEL"
F=log4j-1.2-api/src/main/java/org/apache/log4j/Category.java
T=log4j-1.2-api/src/test/java/org/apache/log4j/CategoryLockSuggestionTest.java
mkdir -p "$OUT"
cd "$WT"
[ -z "$(git status --porcelain)" ] || { echo "worktree not clean" >&2; git status --short >&2; exit 2; }
restore() {
  git checkout -- "$F"
  [ -f "$T" ] && rm "$T"
}
trap restore EXIT
cp "$HERE/src/suggestion/java/org/apache/log4j/CategoryLockSuggestionTest.java" "$T"
if [ -n "$BLOCK" ]; then
  python3 -I - "$F" "$BLOCK" <<'PYEOF' | tee "$OUT/unwrap.txt"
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
fi
{
  echo "#### $LABEL · $(git rev-parse --short=10 HEAD) · block ${BLOCK:-none} · $(date '+%Y-%m-%d %H:%M:%S %Z')"
  git status --short
} > "$OUT/run.txt"
"$MVN1" ./mvnw -B -ntp -pl log4j-1.2-api -am package \
  -Dtest=org.apache.log4j.CategoryLockSuggestionTest -Dsurefire.failIfNoSpecifiedTests=false \
  -Dmaven.test.failure.ignore=true -Dspotless.check.skip=true -Dmaven.javadoc.skip=true > "$OUT/maven.log" 2>&1
grep -E 'Tests run:.*in org\.apache\.log4j|BUILD|\[ERROR\]   |COMPILATION' "$OUT/maven.log" | cut -c1-300 | head -30 >> "$OUT/run.txt"
cp log4j-1.2-api/target/surefire-reports/*CategoryLockSuggestionTest* "$OUT/" 2>/dev/null
cat "$OUT/run.txt"
