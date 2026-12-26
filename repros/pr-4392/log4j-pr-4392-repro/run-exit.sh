#!/bin/bash
set -euo pipefail
BASELINE=2.26.1
CAP_SECONDS=25
ARG="${1:?usage: run-exit.sh <log4j version | jars dir> <label> <idle|pending|delayed>}"
L="${2:?label}"
SCENARIO="${3:?idle|pending|delayed}"
cd "$(dirname "$0")"
OUT="../output/2026-12-04-$L-$SCENARIO"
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
case "$SCENARIO" in
  idle) MAIN="Repro"; ARGS=""; CONF="log4j2.xml" ;;
  pending) MAIN="ExitRepro"; ARGS="62000 400"; CONF="pending.xml" ;;
  delayed) MAIN="ExitRepro"; ARGS="25 50"; CONF="delayed.xml" ;;
  *) echo "unknown scenario $SCENARIO"; exit 2 ;;
esac
echo "classpath log4j jars: $(echo "$CP" | tr ':' '\n' | grep 'log4j-' | tr '\n' ' ')" > "$OUT/result.txt"
START=$(perl -MTime::HiRes=time -e 'printf "%.1f", time')
java -Xmx256m -Dlogdir="$OUT/logs" -Dlog4j2.configurationFile="$CONF" -cp "$CP" $MAIN $ARGS 2>&1 | head -c 200000 > "$OUT/app-stdout.txt" &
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
GZ=0; BAD=0
for f in "$OUT"/logs/*.gz; do
  [ -e "$f" ] || continue
  GZ=$((GZ + 1))
  gzip -t "$f" 2>/dev/null || BAD=$((BAD + 1))
done
{
  cat "$OUT/app-stdout.txt"
  echo "files left: $(ls -l "$OUT/logs" | awk 'NR>1{print $9"="$5}' | tr '\n' ' ')"
  if [ "$GZ" -ge 1 ] && [ "$BAD" -eq 0 ]; then echo "PASS control: archive written and valid observed=gz=$GZ corrupt=$BAD"; else echo "FAIL control: archive written and valid observed=gz=$GZ corrupt=$BAD"; fi
  if [ "$EXITED" = yes ]; then echo "PASS JVM exits on its own after main returns observed=process gone after ${ELAPSED}s (cap ${CAP_SECONDS}s)"; else echo "FAIL JVM exits on its own after main returns observed=still running at the ${CAP_SECONDS}s cap, killed"; fi
} >> "$OUT/result.txt"
rm -f "$OUT"/logs/*
rmdir "$OUT/logs"
cat "$OUT/result.txt"
