#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
CAP_SECONDS=20
ARG="${1:?usage: run.sh <log4j version | jars dir> [label]}"
L="${2:-$(basename "$ARG")}"
cd "$(dirname "$0")"
OUT="../output/$L"
if [ -e "$OUT" ]; then echo "output folder $OUT exists, pick another label"; exit 2; fi
mkdir -p "$OUT/logs"
if [ -d "$ARG" ]; then
  if [ -z "$(ls "$ARG"/log4j-core-*.jar 2>/dev/null)" ]; then echo "no log4j-core jar in $ARG"; exit 2; fi
  RESOLVE="$BASELINE"
else
  RESOLVE="$ARG"
fi
mvn -q -Dlog4j.version="$RESOLVE" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >/dev/null
CP="target/classes"
for e in $(tr ':' ' ' < target/cp.txt); do
  a=$(basename "$e" | sed -E 's/-[0-9]+\.[0-9]+\.[0-9]+.*\.jar$//')
  if [ -d "$ARG" ] && [[ "$a" == log4j-* ]] && r=$(ls "$ARG"/"$a"-[0-9]*.jar 2>/dev/null | head -1) && [ -n "$r" ]; then CP="$CP:$r"; else CP="$CP:$e"; fi
done
echo "classpath log4j jars: $(echo "$CP" | tr ':' '\n' | grep 'log4j-' | tr '\n' ' ')" > "$OUT/result.txt"
START=$(perl -MTime::HiRes=time -e 'printf "%.1f", time')
java -Xmx256m -Dlogdir="$OUT/logs" -cp "$CP" Repro 2>&1 | head -c 200000 > "$OUT/app-stdout.txt" &
sleep 0.3
PID=$(pgrep -f "logdir=$OUT/logs" | head -1 || true)
EXITED=no
for _ in $(seq 1 $((CAP_SECONDS * 2))); do
  if [ -z "$PID" ] || ! kill -0 "$PID" 2>/dev/null; then EXITED=yes; break; fi
  sleep 0.5
done
if [ "$EXITED" = no ]; then kill "$PID"; fi
wait || true
ELAPSED=$(perl -MTime::HiRes=time -e 'printf "%.1f", time - $ARGV[0]' "$START")
GZ=$(ls "$OUT/logs" | grep -c '\.gz$' || true)
THREADS=$(grep -o 'after the last rollover=[0-9]*' "$OUT/app-stdout.txt" | cut -d= -f2)
{
  cat "$OUT/app-stdout.txt"
  if [ "${GZ:-0}" -ge 30 ]; then echo "PASS control: all 30 appenders rolled observed=gz=$GZ"; else echo "FAIL control: all 30 appenders rolled observed=gz=${GZ:-0}"; fi
  if [ "${THREADS:-x}" = 0 ]; then echo "PASS no idle RollingFileManager thread observed=$THREADS"; else echo "FAIL no idle RollingFileManager thread observed=${THREADS:-none printed}"; fi
  if [ "$EXITED" = yes ]; then echo "PASS JVM exits on its own after main returns observed=process gone after ${ELAPSED}s (cap ${CAP_SECONDS}s)"; else echo "FAIL JVM exits on its own after main returns observed=still running at the ${CAP_SECONDS}s cap, killed"; fi
} >> "$OUT/result.txt"
rm -f "$OUT"/logs/*
rmdir "$OUT/logs"
cat "$OUT/result.txt"
