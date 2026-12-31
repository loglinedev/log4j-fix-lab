#!/bin/bash
set -uo pipefail
V="${1:?usage: reach.sh <log4j version> [runs] [cell name ...]}"
RUNS="${2:-5}"
shift; shift 2>/dev/null || true
ONLY=" $* "
cd "$(dirname "$0")"
HERE="$PWD"
R="$HOME/.m2/repository"
API="$R/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar"
CORE="$R/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar"
DIS="$R/com/lmax/disruptor/3.4.4/disruptor-3.4.4.jar"
for j in "$API" "$CORE" "$DIS"; do [ -s "$j" ] || { echo "missing jar: $(basename "$j")" >&2; exit 2; }; done
OUT="$HERE/../output/reach-$V"; mkdir -p "$OUT"
mkdir -p "$HERE/target"; WORK=$(mktemp -d "$HERE/target/reach-XXXXXX")
mkdir -p "$WORK/app" "$WORK/provider/META-INF/services"
javac -d "$WORK/app" -cp "$API" src/main/java/Reach.java
javac -d "$WORK/provider" -cp "$API:$CORE" src/main/java/ReachProvider.java
echo ReachProvider > "$WORK/provider/META-INF/services/org.apache.logging.log4j.core.util.ContextDataProvider"
cp src/main/reach/*.xml "$WORK/"
GC="-Dlog4j2.garbagefreeThreadContextMap=true"
TL="-Dlog4j2.enable.threadlocals=true"
ASYNC="-Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector"
CELLS=(
"reporter|$GC $TL|after|reach-file.xml|reporter|1|1000"
"gcfree-threadlocals-unset|$GC|after|reach-file.xml|reporter|1|1000"
"threadContextMap-GarbageFree|-Dlog4j2.threadContextMap=GarbageFree $TL|after|reach-file.xml|reporter|1|1000"
"default-map|$TL|after|reach-file.xml|reporter|1|1000"
"threadContextMap-WebApp|-Dlog4j2.threadContextMap=WebApp $TL|after|reach-file.xml|reporter|1|1000"
"threadContextMap-NoOp|-Dlog4j2.threadContextMap=NoOp $TL|after|reach-file.xml|reporter|1|1000"
"disableThreadContextMap|$GC $TL -Dlog4j2.disableThreadContextMap=true|after|reach-file.xml|reporter|1|1000"
"disableThreadContext|$GC $TL -Dlog4j2.disableThreadContext=true|after|reach-file.xml|reporter|1|1000"
"gcfree-inheritable|$GC $TL -Dlog4j2.isThreadContextMapInheritable=true|after|reach-file.xml|reporter|1|1000"
"gcfree-threadlocals-false|$GC -Dlog4j2.enable.threadlocals=false|after|reach-file.xml|reporter|1|1000"
"gcfree-no-provider|$GC $TL|none|reach-file.xml|reporter|1|1000"
"gcfree-provider-before-core|$GC $TL|before|reach-file.xml|reporter|1|1000"
"gcfree-property-no-provider|$GC $TL|none|reach-file-property.xml|reporter|1|1000"
"gcfree-asyncroot|$GC|after|reach-file-asyncroot.xml|reporter|1|1000"
"gcfree-async-provider|$GC $ASYNC|after|reach-file.xml|reporter|5000|5000"
"gcfree-async-property-no-provider|$GC $ASYNC|none|reach-file-property.xml|reporter|5000|5000"
"gcfree-async-provider-20000|$GC $ASYNC|after|reach-file.xml|reporter|5000|20000"
"gcfree-async-provider-before-core|$GC $ASYNC|before|reach-file.xml|reporter|5000|5000"
"default-map-async-provider|$ASYNC|after|reach-file.xml|reporter|5000|5000"
"default-map-async-property-no-provider|$ASYNC|none|reach-file-property.xml|reporter|5000|5000"
"gcfree-initial-capacity-4|$GC $TL -Dlog4j2.ThreadContext.initial.capacity=4|after|reach-file.xml|reporter|1|1000"
"gcfree-initial-capacity-4-shrink|$GC $TL -Dlog4j2.ThreadContext.initial.capacity=4|after|reach-file.xml|shrink|1|1000"
)
{
  echo "log4j-api: $(basename "$API") sha256 $(shasum -a 256 "$API" | cut -d' ' -f1)"
  echo "log4j-core: $(basename "$CORE") sha256 $(shasum -a 256 "$CORE" | cut -d' ' -f1)"
  echo "disruptor: $(basename "$DIS") sha256 $(shasum -a 256 "$DIS" | cut -d' ' -f1)"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "runs per cell: $RUNS"
  cd "$WORK"
  for cell in "${CELLS[@]}"; do
    IFS='|' read -r name props order config sequence first second <<<"$cell"
    if [ "$ONLY" != "  " ] && [ "${ONLY/ $name /}" = "$ONLY" ]; then continue; fi
    case "$order" in
      after) CP="$API:$CORE:$DIS:app:provider" ;;
      before) CP="provider:$API:$CORE:$DIS:app" ;;
      none) CP="$API:$CORE:$DIS:app" ;;
    esac
    echo "== $name | $props | provider $order | $config | sequence $sequence"
    for run in $(seq 1 "$RUNS"); do
      rm -f out.log
      java -Xmx256m $props -Dlog4j2.configurationFile="$config" -Dout.file=out.log -cp "$CP" Reach "$sequence" "$first" "$second" 2>&1 | head -c 20000 > err.txt
      rc=${PIPESTATUS[0]}
      touch out.log
      f=$(grep -c '^First' out.log); s=$(grep -c '^Second' out.log)
      sa=$(grep -c '^Second .*a=1' out.log); sp=$(grep -c '^Second .*span_id=s' out.log)
      ex=$(grep -c 'caught java.lang.ArrayIndexOutOfBoundsException\|^java.lang.ArrayIndexOutOfBoundsException' err.txt)
      echo "run $run: exit $rc, First $f of $first, Second $s of $second, Second with a=1 $sa, Second with span_id=s $sp, ArrayIndexOutOfBoundsException lines in the first 20000 bytes of output $ex"
      if [ "$run" = 1 ]; then
        echo "  last line of the file: $(tail -1 out.log | head -c 300)"
        echo "  output, first 3 lines: $(head -3 err.txt | head -c 700)"
      fi
    done
  done
} 2>&1 | tee "$OUT/result.txt"
rm -rf "$WORK"
