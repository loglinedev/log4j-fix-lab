#!/bin/bash
set -uo pipefail
V="${1:?usage: reach.sh <log4j version> <config file under config/> <label> [runs]}"
C="${2:?config file}"
L="${3:?label}"
N="${4:-1}"
cd "$(dirname "$0")"
OUT="../output/reach-$V/$L"
rm -rf "$OUT"; mkdir -p "$OUT"
MAVEN_OPTS="-Xmx256m" mvn -q -o -Dlog4j.version="$V" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt 2>&1 | head -c 20000
CP="target/classes:$(cat target/cp.txt)"
{
  java -version 2>&1 | head -1
  { tr ':' '\n' < target/cp.txt; echo; } | grep . | while read -r jar; do echo "$(shasum -a 256 "$jar" | cut -d' ' -f1)  $(basename "$jar")"; done
} > "$OUT/jars.txt"

app() {
  local dir="$1" run="$2" seconds="$3"
  echo "$(date +%H:%M:%S) start $run for ${seconds}s" >> "$dir/timeline.txt"
  java -Xmx256m -Dlogdir="$dir/logs" -Dlog4j2.configurationFile="config/$C" -cp "$CP" Reach "$run" "$seconds" 2> >(grep -E 'prev file time|LastRollForFile|FileRenameAction|GzCompressAction|scheduled cron expression|ERROR' | sed "s|$PWD/||g" | head -c 20000 > "$dir/status-$run.txt") | tee -a "$dir/expected.txt"
  echo "$(date +%H:%M:%S) stop $run" >> "$dir/timeline.txt"
}

lines() {
  for f in "$@"; do
    case "$f" in *.gz) gzip -dc "$f" ;; *) cat "$f" ;; esac
  done
}

count() {
  local dir="$1" name="$2" expected found setting
  expected=$(awk -F'lines=' '{s+=$2} END {print s}' "$dir/expected.txt")
  for setting in "$dir"/logs/*/; do
    found=$(lines "$setting"* | grep -oE 'run=[A-Z0-9]+ seq=[0-9]+' | sort -u | wc -l | tr -d ' ')
    echo "$name setting=$(basename "$setting") version=$V logged=$expected found=$found lost=$((expected - found))" | tee -a "$OUT/result.txt"
    ( cd "$setting" && for f in *; do echo "  $f $(lines "$f" | wc -l | tr -d ' ') lines, first: $(lines "$f" | head -1 | cut -c1-34), last: $(lines "$f" | tail -1 | cut -c1-34)"; done ) >> "$OUT/result.txt"
  done
  rm -rf "$dir/logs"
}

for i in $(seq 1 "$N"); do
  D="$OUT/run-$i"
  mkdir -p "$D"
  while [ "$(date +%S)" != "26" ]; do sleep 0.2; done
  NOW=$(date +%s)
  RESTART=$(( NOW - NOW % 60 + 120 + 49 ))
  app "$D" "R${i}A" 20
  while [ "$(date +%s)" -lt "$RESTART" ]; do sleep 0.2; done
  app "$D" "R${i}B" 25
  count "$D" "run=$i"
done
