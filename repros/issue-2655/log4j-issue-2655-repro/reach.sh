#!/bin/bash
set -uo pipefail
USAGE="usage: reach.sh <log4j version> <felix|equinox> <direct|startlevel> <setting|all> [runs] [timeout seconds] [label suffix]
direct: bundles are started by framework.start(); startlevel: bundles sit at start level 4, the framework begins at 1 and the launcher calls FrameworkStartLevel.setStartLevel(4)
settings: api-started-main api-started-activator api-lazy-main api-notstarted-main api-started-main-simpleprovider
          core-started-main core-lazy-main toslf4j-started-main toslf4j-lazy-main tojul-started-main tojul-lazy-main"
V="${1:?$USAGE}"; FW="${2:?$USAGE}"; RAISE="${3:?$USAGE}"; SETTING="${4:?$USAGE}"; RUNS="${5:-5}"; TIMEOUT="${6:-10}"; SUFFIX="${7:-}"
case "$RAISE" in direct|startlevel) ;; *) echo "$USAGE" >&2; exit 2 ;; esac
cd "$(dirname "$0")"
HERE="$PWD"
MVN1="$HOME/apache/log4j-wt/mvn1"
M2="$HOME/.m2/repository"
L="$M2/org/apache/logging/log4j"
[ -x "$MVN1" ] || { echo "no $MVN1" >&2; exit 2; }

jar_of() {
  local A="$1"
  if [ -s "$L/$A/$V/$A-$V.jar" ]; then echo "$L/$A/$V/$A-$V.jar"; else echo "$HERE/target/jars/$A-$V.jar"; fi
}
API="$(jar_of log4j-api)"; CORE="$(jar_of log4j-core)"; TOSLF4J="$(jar_of log4j-to-slf4j)"; TOJUL="$(jar_of log4j-to-jul)"
SLF4J_API="$M2/org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar"
SLF4J_SIMPLE="$M2/org/slf4j/slf4j-simple/1.7.36/slf4j-simple-1.7.36.jar"
case "$FW" in
  felix) FWJAR="$M2/org/apache/felix/org.apache.felix.framework/7.0.5/org.apache.felix.framework-7.0.5.jar" ;;
  equinox) FWJAR="$M2/org/eclipse/platform/org.eclipse.osgi/3.24.300/org.eclipse.osgi-3.24.300.jar" ;;
  *) echo "$USAGE" >&2; exit 2 ;;
esac
for J in "$API" "$CORE" "$TOSLF4J" "$TOJUL" "$SLF4J_API" "$SLF4J_SIMPLE" "$FWJAR"; do
  [ -s "$J" ] || { echo "missing jar: $J" >&2; exit 2; }
done

BUILD="$HERE/target/build-$V-$FW"
CLIENT="$BUILD/repro-client.jar"
if [ ! -s "$CLIENT" ] || [ ! -s "$BUILD/launcher/OsgiReach.class" ]; then
  rm -rf "$BUILD"; mkdir -p "$BUILD/launcher" "$BUILD/client"
  "$MVN1" javac -J-Xmx256m -cp "$FWJAR" -d "$BUILD/launcher" src/main/java/OsgiReach.java 2>&1 | head -c 20000
  "$MVN1" javac -J-Xmx256m -cp "$FWJAR:$API" -d "$BUILD/client" src/client/java/repro/client/ClientActivator.java 2>&1 | head -c 20000
  printf '%s\n' 'Bundle-ManifestVersion: 2' 'Bundle-SymbolicName: repro.client' 'Bundle-Version: 1.0.0' \
    'Bundle-Activator: repro.client.ClientActivator' 'Import-Package: org.osgi.framework,org.apache.logging.log4j' > "$BUILD/manifest.txt"
  "$MVN1" jar -J-Xmx256m cfm "$CLIENT" "$BUILD/manifest.txt" -C "$BUILD/client" . 2>&1 | head -c 20000
fi

run_setting() {
  local S="$1" API_START PROVIDER_START CALL JVM="" PROVIDERS=()
  case "$S" in
    api-started-main) API_START=eager; PROVIDER_START=none; CALL=main ;;
    api-started-activator) API_START=eager; PROVIDER_START=none; CALL=activator ;;
    api-lazy-main) API_START=lazy; PROVIDER_START=none; CALL=main ;;
    api-notstarted-main) API_START=none; PROVIDER_START=none; CALL=main ;;
    api-started-main-simpleprovider) API_START=eager; PROVIDER_START=none; CALL=main
      JVM="-Dlog4j.provider=org.apache.logging.log4j.simple.internal.SimpleProvider" ;;
    core-started-main) API_START=eager; PROVIDER_START=eager; CALL=main; PROVIDERS=("$CORE") ;;
    core-lazy-main) API_START=eager; PROVIDER_START=lazy; CALL=main; PROVIDERS=("$CORE") ;;
    toslf4j-started-main) API_START=eager; PROVIDER_START=eager; CALL=main; PROVIDERS=("$SLF4J_API" "$SLF4J_SIMPLE" "$TOSLF4J") ;;
    toslf4j-lazy-main) API_START=eager; PROVIDER_START=lazy; CALL=main; PROVIDERS=("$SLF4J_API" "$SLF4J_SIMPLE" "$TOSLF4J") ;;
    tojul-started-main) API_START=eager; PROVIDER_START=eager; CALL=main; PROVIDERS=("$TOJUL") ;;
    tojul-lazy-main) API_START=eager; PROVIDER_START=lazy; CALL=main; PROVIDERS=("$TOJUL") ;;
    *) echo "$USAGE" >&2; exit 2 ;;
  esac
  local OUT="$HERE/../output/reach-$V/$FW-$RAISE-$S$SUFFIX"
  mkdir -p "$OUT"
  local N
  for N in $(seq 1 "$RUNS"); do
    local STORE
    STORE=$(mktemp -d "$HERE/target/store-XXXXXX")
    {
      echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
      echo "java: $(java -version 2>&1 | head -1)"
      echo "setting: $S (api bundle start=$API_START, provider bundles start=$PROVIDER_START, call from=$CALL, bundles started by=$RAISE${JVM:+, $JVM})"
      echo "framework jar: $(basename "$FWJAR")"
      echo "bundles in install order: $(basename "$API") ${PROVIDERS[*]+$(for P in "${PROVIDERS[@]}"; do basename "$P"; done | tr '\n' ' ')}repro-client.jar"
      "$MVN1" java -Xmx256m $JVM -cp "$FWJAR:$BUILD/launcher" OsgiReach "$STORE" "$API_START" "$PROVIDER_START" "$CALL" "$TIMEOUT" "$RAISE" \
        "$API" "$CLIENT" ${PROVIDERS[@]+"${PROVIDERS[@]}"} 2>&1 | head -c 20000
      echo "exit: ${PIPESTATUS[0]}"
    } > "$OUT/run-$N.txt" 2>&1
    rm -rf "$STORE"
    echo "$V $FW $RAISE $S run $N: $(grep -m1 '^RESULT' "$OUT/run-$N.txt" || echo 'no RESULT line')"
  done
}

if [ "$SETTING" = all ]; then
  for S in api-started-main api-started-activator api-lazy-main api-notstarted-main api-started-main-simpleprovider \
           core-started-main core-lazy-main toslf4j-started-main toslf4j-lazy-main tojul-started-main tojul-lazy-main; do
    run_setting "$S"
  done
else
  run_setting "$SETTING"
fi
