#!/bin/bash
set -uo pipefail
L="${1:-2.26.1}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd ../.. && pwd)/output/boot-$L"; rm -rf "$OUT"; mkdir -p "$OUT"
RUNS="${RUNS:-5}"
REQUESTS="${REQUESTS:-50000}"
CLIENTS="${CLIENTS:-16}"
PORT="${PORT:-18081}"
rm -rf target
mvn -q -Dlog4j2.version="$L" package >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
cpu_seconds() { ps -o time= -p "$1" | awk -F'[:.]' '{ n=NF; s=$(n-1)+$(n)/100; if (n>=3) s+=$(n-2)*60; if (n>=4) s+=$(n-3)*3600; printf "%.2f", s }'; }
RAW="$OUT/raw.tsv"
printf 'config\tvirtual\trequests_per_s\tmean_ms\tp99_ms\tfailed\tserver_cpu_us_per_request\n' >"$RAW"
for C in off sync async-disruptor; do
  for VT in false true; do
    rm -f target/boot.log
    "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -jar target/boot.jar --server.port="$PORT" --logging.config=cfg/$C.xml --spring.threads.virtual.enabled=$VT 2>&1 | head -c 200000 >"$OUT/app-$C-$VT.txt" &
    for _ in $(seq 1 60); do curl -s -o /dev/null "http://127.0.0.1:$PORT/order/1" && break; sleep 0.5; done
    PID="$(lsof -ti tcp:"$PORT" -sTCP:LISTEN | head -1)"
    [[ -n "$PID" ]] || { printf '%s\t%s\tFAILED\n' "$C" "$VT" >>"$RAW"; continue; }
    ab -q -k -n 30000 -c "$CLIENTS" "http://127.0.0.1:$PORT/order/7" >/dev/null 2>&1
    for R in $(seq 1 "$RUNS"); do
      BEFORE="$(cpu_seconds "$PID")"
      ab -q -k -n "$REQUESTS" -c "$CLIENTS" "http://127.0.0.1:$PORT/order/7" >"$OUT/ab-$C-$VT-$R.txt" 2>&1
      AFTER="$(cpu_seconds "$PID")"
      RPS="$(awk '/^Requests per second/ {print $4}' "$OUT/ab-$C-$VT-$R.txt")"
      MEAN="$(awk '/^Time per request/ && !/across/ {print $4}' "$OUT/ab-$C-$VT-$R.txt")"
      P99="$(awk '$1=="99%" {print $2}' "$OUT/ab-$C-$VT-$R.txt")"
      FAILED="$(awk '/^Failed requests/ {print $3}' "$OUT/ab-$C-$VT-$R.txt")"
      CPU="$(awk -v a="$AFTER" -v b="$BEFORE" -v n="$REQUESTS" 'BEGIN { printf "%.1f", (a-b)*1e6/n }')"
      printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$C" "$VT" "${RPS:-FAILED}" "${MEAN:-}" "${P99:-}" "${FAILED:-}" "$CPU" >>"$RAW"
    done
    kill "$PID" 2>/dev/null; wait 2>/dev/null
    WRITTEN=0; [[ -f target/boot.log ]] && WRITTEN="$(grep -c ' orders ' target/boot.log)"
    EXPECTED=0; [[ "$C" != off ]] && EXPECTED="$(( (1 + 30000 + RUNS * REQUESTS) * 5 ))"
    printf '%s | virtual threads %s | log lines expected %s | written %s | lost %s\n' "$C" "$VT" "$EXPECTED" "$WRITTEN" "$((EXPECTED-WRITTEN))" >>"$OUT/lines.txt"
    rm -f target/boot.log
  done
done
{
  echo "Spring Boot 3.4.3, log4j-core $L, $("$JAVA" -version 2>&1 | head -1), ab -k -n $REQUESTS -c $CLIENTS, $RUNS runs, 5 log lines per request"
  python3 summarize.py "$RAW"
  cat "$OUT/lines.txt"
} | tee "$OUT/result.txt"
exit 0
