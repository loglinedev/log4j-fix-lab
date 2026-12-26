#!/bin/zsh
set -e
U="usage: run.sh <log4j version on Central> <what> [args] | run.sh head <jar dir> <label> <what> [args]
what: prevfire | forced [runs] | warm <trials> <maxLeadMicros> [debug] | cold <jvms> <maxLeadMicros> [debug] | config <trials> <maxLeadMicros> [debug|quiet]
env: LOAD=<n> busy threads beside the start (warm and cold)"
V="${1:?$U}"
cd "$(dirname "$0")"
HERE="$PWD"
if [ "$V" = head ]; then
  J="${2:?jar directory}"; L="${3:?label}"; shift 3
  case "$J" in /*) ;; *) J="$HERE/$J" ;; esac
  API=$(ls "$J"/log4j-api-*.jar | head -1); CORE=$(ls "$J"/log4j-core-*.jar | head -1)
  [ -s "$API" ] && [ -s "$CORE" ] || { echo "no log4j-api / log4j-core jar in $J" >&2; exit 2; }
  LIB="$API:$CORE"
else
  L="$V"; shift 1
  mkdir -p target
  [ -s "target/cp-$V.txt" ] || mvn -q -o -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null 2>&1 \
    || mvn -q -Dlog4j.version="$V" dependency:build-classpath -Dmdep.outputFile="target/cp-$V.txt" >/dev/null
  LIB=$(cat "target/cp-$V.txt")
fi
WHAT="${1:?$U}"
C="target/classes-$L"
OUT="../output/$L"
mkdir -p "$C" "$OUT"
javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/PrevFire.java src/main/java/Issue4529Config.java
case "$L" in 3.*) ;; *) javac -nowarn --release 8 -proc:none -cp "$LIB" -d "$C" src/main/java/org/apache/logging/log4j/core/appender/rolling/*.java ;; esac
R="$OUT/result.txt"
STAMP=$(date -u +%Y%m%dT%H%M%SZ)
JARS="$(echo "$LIB" | tr ':' '\n' | grep -E 'log4j-(api|core)-' | xargs -n1 basename | tr '\n' ' ')"
jvm() {
  local cap=$1; shift
  perl -e 'alarm shift; exec @ARGV' $cap java -Xmx128m -Dload="${LOAD:-0}" -cp "$C:$LIB" "$@"
}
case "$WHAT" in
  prevfire)
    echo "#### $L prevfire · $STAMP · jars: $JARS" | tee -a "$R"
    jvm 30 PrevFire 2>&1 | head -c 20000 | tee "$OUT/prevfire-$STAMP.txt" | grep -E '^SIG|Exception' | tee -a "$R"
    ;;
  forced)
    RUNS="${2:-1}"
    for N in $(seq 1 "$RUNS"); do
      S2=$(date -u +%Y%m%dT%H%M%SZ)-$N
      echo "#### $L forced run $N of $RUNS · $S2 · jars: $JARS" | tee -a "$R"
      jvm 30 org.apache.logging.log4j.core.appender.rolling.Issue4529Forced "$OUT/forced-$S2/logs" 2>&1 | head -c 100000 | grep -vE '^\s+at ' | cut -c1-400 | tee "$OUT/forced-$S2.txt" | grep -E '^SIG|Exception' | tee -a "$R"
    done
    ;;
  warm)
    T="${2:?trials}"; LEAD="${3:?max lead in microseconds}"; D="${4:-}"
    echo "#### $L warm · one JVM, $T starts, lead 0..$LEAD us before a tick, status ${D:-off}, busy threads ${LOAD:-0} · $STAMP · jars: $JARS" | tee -a "$R"
    if [ "$D" = debug ]; then
      jvm $((T * 3 + 60)) -Dlog4j2.debug=true org.apache.logging.log4j.core.appender.rolling.Issue4529Race "$OUT/warm-$STAMP/trials" "$T" "$LEAD" "$L" 2> >(head -c 3000000 > "$OUT/warm-$STAMP-status-stderr.txt") | head -c 2000000 > "$OUT/warm-$STAMP.txt"
    else
      jvm $((T * 3 + 60)) org.apache.logging.log4j.core.appender.rolling.Issue4529Race "$OUT/warm-$STAMP/trials" "$T" "$LEAD" "$L" 2> >(head -c 300000 > "$OUT/warm-$STAMP-stderr.txt") | head -c 2000000 > "$OUT/warm-$STAMP.txt"
    fi
    grep -E '^SIG| HIT|SCHEDULER-ERROR|other' "$OUT/warm-$STAMP.txt" | cut -c1-600 | tee -a "$R"
    ;;
  cold)
    T="${2:?jvms}"; LEAD="${3:?max lead in microseconds}"; D="${4:-}"
    echo "#### $L cold · $T JVMs, one start each, lead 0..$LEAD us before a tick, status ${D:-off}, busy threads ${LOAD:-0} · $STAMP · jars: $JARS" | tee -a "$R"
    : > "$OUT/cold-$STAMP.txt"
    for N in $(seq 1 "$T"); do
      if [ "$D" = debug ]; then
        jvm 30 -Dlog4j2.debug=true org.apache.logging.log4j.core.appender.rolling.Issue4529Race "$OUT/cold-$STAMP/jvm-$N" 1 "$LEAD" "$L" 2> >(head -c 20000 > "$OUT/cold-$STAMP-last-status-stderr.txt") | head -c 20000 | grep '^TRIAL' >> "$OUT/cold-$STAMP.txt" || true
      else
        jvm 30 org.apache.logging.log4j.core.appender.rolling.Issue4529Race "$OUT/cold-$STAMP/jvm-$N" 1 "$LEAD" "$L" 2>/dev/null | head -c 20000 | grep '^TRIAL' >> "$OUT/cold-$STAMP.txt" || true
      fi
    done
    python3 -I - "$OUT/cold-$STAMP.txt" "$L" "$T" "$LEAD" "${D:-off}" <<'PY' | tee -a "$R"
import re, sys
rows = [l for l in open(sys.argv[1]) if l.startswith("TRIAL")]
hit = [l for l in rows if " HIT" in l]
ok = [l for l in rows if l.rstrip().endswith(" ok")]
late = [l for l in rows if " late" in l]
err = [l for l in rows if "SCHEDULER-ERROR" in l]
init = sorted(int(re.search(r"init=(\d+)us", l).group(1)) for l in rows) or [0]
lead = int(sys.argv[4]); n = 10; hb = [0] * n; fb = [0] * n
for l in rows:
    b = min(n - 1, int(re.search(r"lead=(\d+)us", l).group(1)) * n // (lead + 1))
    if " HIT" in l: hb[b] += 1; fb[b] += 1
    elif l.rstrip().endswith(" ok"): fb[b] += 1
for l in hit: print(l.rstrip()[:600])
print("SIG RACE-COLD %s status=%s maxLead=%sus hits=%d of %d JVMs (fired before the tick passed: %d, named right: %d, too late for this tick: %d, scheduler errors: %d, no result: %d) initMedian=%dus | hits/fired by lead bucket: %s"
      % (sys.argv[2], sys.argv[5], lead, len(hit), int(sys.argv[3]), len(hit) + len(ok), len(ok), len(late), len(err), int(sys.argv[3]) - len(rows), init[len(init) // 2],
         " ".join("%dus:%d/%d" % (b * (lead + 1) // n, hb[b], fb[b]) for b in range(n))))
PY
    ;;
  config)
    T="${2:?trials}"; LEAD="${3:?max lead in microseconds}"; D="${4:-debug}"
    X="$HERE/src/main/resources/cron-only.xml"; [ "$D" = debug ] || X="$HERE/src/main/resources/cron-only-quiet.xml"
    echo "#### $L config · one JVM, $T starts of $(basename "$X") through Configurator.initialize, lead 0..$LEAD us before a tick · $STAMP · jars: $JARS" | tee -a "$R"
    jvm $((T * 4 + 60)) Issue4529Config "$OUT/config-$STAMP/trials" "$T" "$LEAD" "$L" "$X" 2> >(head -c 3000000 > "$OUT/config-$STAMP-status-stderr.txt") | head -c 2000000 > "$OUT/config-$STAMP.txt"
    grep -E '^SIG|LOST|other' "$OUT/config-$STAMP.txt" | cut -c1-600 | tee -a "$R"
    ;;
  *) echo "$U" >&2; exit 2 ;;
esac
