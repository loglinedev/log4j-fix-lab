#!/bin/bash
set -uo pipefail
L="${1:-2.26.1}"
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA21_HOME:-$(/usr/libexec/java_home -v 21)}"
JAVA="$JAVA_HOME/bin/java"
OUT="$(cd ../.. && pwd)/output/boot-$L"; rm -rf "$OUT"; mkdir -p "$OUT"
RUNS="${RUNS:-5}"
REQUESTS="${REQUESTS:-30000}"
CLIENTS="${CLIENTS:-16}"
PORT="${PORT:-18083}"
rm -rf target
mvn -q -Dlog4j2.version="$L" package >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; exit 1; }
: >"$OUT/summary.txt"
for C in all-debug info-only buffered; do
  rm -f target/boot.log
  "$JAVA" -Xms1g -Xmx1g -Dbench.out=target -jar target/boot.jar --server.port="$PORT" --logging.config=cfg/$C.xml 2>&1 | head -c 200000 >"$OUT/app-$C.txt" &
  for _ in $(seq 1 60); do curl -s -o /dev/null "http://127.0.0.1:$PORT/order" && break; sleep 0.5; done
  PID="$(lsof -ti tcp:"$PORT" -sTCP:LISTEN | head -1)"
  [[ -n "$PID" ]] || { echo "$C | app did not start" >>"$OUT/summary.txt"; continue; }
  ab -q -k -n 10000 -c "$CLIENTS" "http://127.0.0.1:$PORT/order" >/dev/null 2>&1
  RPS=""
  for R in $(seq 1 "$RUNS"); do
    ab -q -k -n "$REQUESTS" -c "$CLIENTS" "http://127.0.0.1:$PORT/order" >"$OUT/ab-$C-$R.txt" 2>&1
    RPS="$RPS $(awk '/^Requests per second/ {print $4}' "$OUT/ab-$C-$R.txt")"
  done
  kill "$PID" 2>/dev/null; wait 2>/dev/null
  python3 - "$C" target/boot.log $RPS >>"$OUT/summary.txt" <<'PY'
import collections, os, sys
mode, path, rps = sys.argv[1], sys.argv[2], [float(x) for x in sys.argv[3:]]
counts = collections.Counter(); lines = 0; size = 0
with open(path, encoding="latin-1") as handle:
    for line in handle:
        at = line.find(" r-")
        if at < 0 or " orders " not in line:
            continue
        lines += 1; size += len(line)
        counts[line[at + 1: line.index(" ", at + 1)]] += 1
ids = [int(k[2:]) for k in counts] or [0]
total = max(ids) + 1
failed = [i for i in range(total) if i % 100 == 99]
full = sum(1 for i in failed if counts.get(f"r-{i}", 0) == 10)
print(f"{mode} | {total} | {len(failed)} | {full} | {lines} | {size / 1e6:.1f} | {min(rps):.0f}-{max(rps):.0f}")
PY
  rm -f target/boot.log
done
{
  echo "Spring Boot 3.4.3 (Tomcat), log4j-core $L, $("$JAVA" -version 2>&1 | head -1), ab -k -c $CLIENTS, $RUNS runs of $REQUESTS requests after 10000 warm-up, 2 INFO + 8 DEBUG lines per request, every 100th request fails"
  echo "mode | requests | failed requests | with full trail | lines written | MB written | requests/s"
  cat "$OUT/summary.txt"
} | tee "$OUT/result.txt"
exit 0
