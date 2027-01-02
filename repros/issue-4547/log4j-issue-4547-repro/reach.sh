#!/bin/bash
set -uo pipefail
V="${1:?usage: reach.sh <log4j version> <runs> <variant>...}"
RUNS="${2:?runs}"
shift 2
VARIANTS=("$@")
cd "$(dirname "$0")"
M2="$HOME/.m2/repository"
API="$M2/org/apache/logging/log4j/log4j-api/$V/log4j-api-$V.jar"
CORE="$M2/org/apache/logging/log4j/log4j-core/$V/log4j-core-$V.jar"
DIS="$M2/com/lmax/disruptor/3.4.4/disruptor-3.4.4.jar"
for j in "$API" "$CORE" "$DIS"; do [ -f "$j" ] || { echo "missing jar: $(basename "$j")"; exit 1; }; done
OUT="../output/reach-$V"
mkdir -p "$OUT/configs" "$OUT/raw" "$OUT/classes"
{ for j in "$API" "$CORE" "$DIS"; do printf '%s  %s\n' "$(shasum -a 256 "$j" | cut -d' ' -f1)" "$(basename "$j")"; done; } > "$OUT/jars.sha256"
javac -J-Xmx256m -nowarn -cp "$API:$CORE" -d "$OUT/classes" src/main/java/ReachApp.java || exit 1

filter_line() {
  case "$1" in
    reporter)  echo '<RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>' ;;
    rawkinds)  echo '<RegexFilter regex="user \{\} did \{\}|user %s did %d|user \{0\} did \{1\}|user sd did 6" useRawMsg="true" onMatch="ACCEPT" onMismatch="DENY"/>' ;;
    rawdeny)   echo '<RegexFilter regex="user \{\} did \{\}" useRawMsg="true" onMatch="DENY" onMismatch="NEUTRAL"/>' ;;
    formatted) echo '<RegexFilter regex=".*user \w+ did \d" useRawMsg="false" onMatch="ACCEPT" onMismatch="DENY"/>' ;;
  esac
}
expected() {
  case "$1" in
    reporter) echo PPDDDD ;;
    rawkinds) echo PPPPPP ;;
    rawdeny) echo DDPPPP ;;
    formatted) echo PPPPPP ;;
  esac
}
jvm_args() {
  case "$1" in
    default) ;;
    async) echo "-Dlog4j2.contextSelector=org.apache.logging.log4j.core.async.AsyncLoggerContextSelector" ;;
    threadlocals-off) echo "-Dlog4j2.enableThreadlocals=false" ;;
    webapp) echo "-Dlog4j2.isWebapp=true" ;;
    messagefactory) echo "-Dlog4j2.messageFactory=org.apache.logging.log4j.message.ParameterizedMessageFactory" ;;
    *) echo "unknown variant $1" >&2; exit 2 ;;
  esac
}
write_config() {
  local pos="$1" f="$2" line ctx="" app="" ref="" lg=""
  line=$(filter_line "$f")
  case "$pos" in
    context) ctx="$line" ;;
    logger) lg="$line" ;;
    appenderref) ref="$line" ;;
    appender) app="$line" ;;
  esac
  cat > "$OUT/configs/$pos-$f.xml" <<XML
<?xml version="1.0" encoding="UTF-8"?>
<Configuration status="WARN">
  $ctx
  <Appenders>
    <Console name="Console">
      $app
      <PatternLayout pattern="PASSED FILTER: %m%n"/>
    </Console>
  </Appenders>
  <Loggers>
    <Root level="INFO">
      $lg
      <AppenderRef ref="Console">$ref</AppenderRef>
    </Root>
  </Loggers>
</Configuration>
XML
}

SUM="$OUT/summary.tsv"
[ -f "$SUM" ] || printf 'version\tvariant\tposition\tfilter\texpected\tresults (calls 1-6, P passes, D dropped) x runs\tverdict\tmessageFactory\n' > "$SUM"
for variant in "${VARIANTS[@]}"; do
  ARGS=$(jvm_args "$variant")
  for pos in appender appenderref logger context; do
    for f in reporter rawkinds rawdeny formatted; do
      write_config "$pos" "$f"
      exp=$(expected "$f")
      : > "$OUT/raw/$variant-$pos-$f.txt"
      results=""
      for r in $(seq 1 "$RUNS"); do
        o=$(java -Xmx256m $ARGS -Dlog4j2.configurationFile="$OUT/configs/$pos-$f.xml" -cp "$OUT/classes:$API:$CORE:$DIS" ReachApp 2>&1 | head -c 4000)
        printf -- '--- run %s\n%s\n' "$r" "$o" >> "$OUT/raw/$variant-$pos-$f.txt"
        s=""
        for n in 1 2 3 4 5 6; do
          if echo "$o" | grep -q "^PASSED FILTER: .*did $n\$"; then s="${s}P"; else s="${s}D"; fi
        done
        results="$results $s"
      done
      mf=$(echo "$o" | grep -m1 '^log4j-core' | sed -E 's/.*messageFactory ([A-Za-z]+).*/\1/')
      tally=$(echo $results | tr ' ' '\n' | sort | uniq -c | awk '{printf "%s x%s ", $2, $1}')
      verdict="as documented"
      for s in $results; do [ "$s" = "$exp" ] || verdict="WRONG"; done
      printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$V" "$variant" "$pos" "$f" "$exp" "$tally" "$verdict" "$mf" >> "$SUM"
    done
  done
done
rm -rf "$OUT/classes"
cat "$SUM"
