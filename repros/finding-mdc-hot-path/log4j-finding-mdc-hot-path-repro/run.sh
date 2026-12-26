#!/bin/bash
set -uo pipefail
V="${1:?usage: run.sh <log4j core version> [label]   (QUICK=1 short pass; ONLY=sync|async; N, WARM, ROUNDS, MAX_MILLIS, DRAIN_POLLS; MVN_FLAGS, default -o)}"
API="$V"; case "$V" in 3.*) API=2.26.1;; esac
cd "$(dirname "$0")"
OUT="$(cd .. && pwd)/output/${2:-$V}"; [ -n "${QUICK:-}" ] && OUT="$OUT-quick"
rm -rf "$OUT"; mkdir -p "$OUT"
PROFILE=(); SELECTOR=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector; LINE=2
if [[ "$V" == 3.* ]]; then PROFILE=(-Pline3x); SELECTOR=org.apache.logging.log4j.async.logger.AsyncLoggerContextSelector; LINE=3; fi
rm -rf target
mvn ${MVN_FLAGS:--o} -q -Dcore.version="$V" -Dapi.version="$API" "${PROFILE[@]+"${PROFILE[@]}"}" package dependency:build-classpath -Dmdep.outputFile=target/cp.txt >"$OUT/build.txt" 2>&1 || { echo "build failed, see $OUT/build.txt"; tail -5 "$OUT/build.txt"; exit 1; }
BASE="target/classes:$(cat target/cp.txt)"
N="${N:-300000}"; WARM="${WARM:-300000}"; ROUNDS="${ROUNDS:-3}"
[ -n "${QUICK:-}" ] && { N=50000; WARM=100000; ROUNDS=1; }
RES="$OUT/result.txt"; ERR="$OUT/stderr.txt"; : >"$RES"; : >"$ERR"
SKIP_ASYNC=""; FILTER=""; MAX_MILLIS="${MAX_MILLIS:-60000}"

one() {
  local MAIN="$1" LOGGER="$2" MAP="$3" PROVIDER="$4" INJECTOR="$5" LAYOUT="$6" ENTRIES="$7" CHECK="${8:-}"
  local CP="$BASE" FILE=/dev/null CONFIG=cfg/pattern.xml
  if [ "$LOGGER" = async ] && [ -n "$SKIP_ASYNC" ]; then return; fi
  if [ -n "$FILTER" ] && [ "$LOGGER" != "$FILTER" ]; then return; fi
  local ARGS=(-Xmx512m -Dprobe.n="$N" -Dprobe.warm="$WARM" -Dprobe.rounds="$ROUNDS" -Dprobe.entries="$ENTRIES" -Dprobe.maxMillis="$MAX_MILLIS" -Dprobe.drainPolls="${DRAIN_POLLS:-250}")
  [ "$LOGGER" = async ] && ARGS+=(-Dlog4j2.contextSelector="$SELECTOR" -Dlog4j.loggerContext.selector="$SELECTOR")
  [ "$MAP" = gcfree ] && ARGS+=(-Dlog4j2.garbagefreeThreadContextMap=true -Dlog4j.threadContext.map.garbageFree=true)
  [ "$PROVIDER" != none ] && { CP="$CP:svc"; ARGS+=(-Dprobe.provider="$PROVIDER"); }
  [ "$INJECTOR" = direct ] && ARGS+=(-Dlog4j2.contextDataInjector=probe.DirectInjector)
  case "$LAYOUT" in
    plain) ARGS+=("-Dprobe.pattern=%m%n");;
    x) ARGS+=("-Dprobe.pattern=%X %m%n");;
    xkey) ARGS+=("-Dprobe.pattern=%X{key00} %m%n");;
    jtl-plain|jtl-mdc) CONFIG=cfg/jtl.xml; ARGS+=("-Dprobe.template=classpath:$LAYOUT.json");;
  esac
  if [ -n "$CHECK" ]; then FILE=target/check.log; rm -f "$FILE"; ARGS+=(-Dprobe.check=true); fi
  ARGS+=(-Dprobe.file="$FILE" -Dlog4j2.configurationFile="$CONFIG" -Dlog4j.configuration.location="$CONFIG")
  java "${ARGS[@]}" -cp "$CP" "$MAIN" "$LOGGER $MAP provider=$PROVIDER injector=$INJECTOR layout=$LAYOUT" 2> >(grep -m 20 -E 'Exception|Error|ERROR' >>"$ERR") | grep -E '^(RESULT|CHECK|TIMEOUT)' | cut -c1-400 | tee -a "$RES"
  if [ "$(tail -1 "$RES")" = TIMEOUT ] && [ "$LOGGER" = async ]; then
    SKIP_ASYNC=1
    echo "SKIPPED the remaining async runs: '$LOGGER $MAP provider=$PROVIDER layout=$LAYOUT' did not finish in ${MAX_MILLIS} ms" | tee -a "$RES"
  fi
}

echo "log4j-core $V, log4j-api $API, $(java -version 2>&1 | head -1), n=$N warm=$WARM rounds=$ROUNDS" | tee -a "$RES"
one probe.Alloc sync default none stock x 2 check
[ "$(grep -c '^CHECK' "$RES")" -ge 1 ] || { echo "first run printed nothing, stopping; see $ERR"; head -5 "$ERR"; exit 1; }
one probe.Alloc sync default fresh stock x 2 check
FILTER="${ONLY:-}"
if [ -n "${QUICK:-}" ]; then
  one probe.Alloc sync default none stock plain 0,5
  one probe.Alloc async default fresh stock plain 0,5
  one probe.Put sync default none stock plain 0
  rm -rf target; exit 0
fi
for LOGGER in sync async; do
  for MAP in default gcfree; do
    [ "$LOGGER $MAP" = "sync default" ] || { one probe.Alloc $LOGGER $MAP none stock x 2 check; one probe.Alloc $LOGGER $MAP fresh stock x 2 check; }
  done
done
one probe.Alloc sync default fresh stock jtl-mdc 2 check
if [ "$LINE" = 2 ]; then
  one probe.Alloc sync default fresh direct x 2 check
  one probe.Alloc async default fresh direct x 2 check
  one probe.Alloc async gcfree fresh direct x 2 check
fi
for LOGGER in sync async; do
  for MAP in default gcfree; do
    for PROVIDER in none const fresh; do
      one probe.Alloc $LOGGER $MAP $PROVIDER stock plain 0,5,20
    done
  done
done
if [ "$LINE" = 2 ]; then
  for LOGGER in sync async; do
    for MAP in default gcfree; do
      for PROVIDER in const fresh; do
        one probe.Alloc $LOGGER $MAP $PROVIDER direct plain 0,5,20
      done
    done
  done
fi
for MAP in default gcfree; do
  for LAYOUT in x xkey jtl-plain jtl-mdc; do
    one probe.Alloc sync $MAP none stock $LAYOUT 5,20
  done
done
one probe.Alloc async default none stock x 5,20
one probe.Alloc async default none stock jtl-mdc 5,20
one probe.Put sync default none stock plain 0
one probe.Put sync gcfree none stock plain 0
rm -rf target
exit 0
