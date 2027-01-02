#!/bin/bash
set -euo pipefail
USAGE="usage: tls-reach.sh <dir with log4j-api and log4j-core jars> <label> [events] [runs] [setting ...]"
D="${1:?$USAGE}"; L="${2:?$USAGE}"; N="${3:-100}"; RUNS="${4:-5}"
shift; shift; shift || true; shift || true
SETTINGS=("$@")
if [ ${#SETTINGS[@]} -eq 0 ]; then
  SETTINGS=(reporter-unchanged reporter-with-root reporter-tcp
    syslog-protocol-ssl-jvm-truststore syslog-protocol-ssl-log4j-properties
    syslog-ssl-truststore syslog-ssl-truststore-no-protocol syslog-ssl-empty-jvm-truststore
    socket-protocol-ssl-jvm-truststore socket-protocol-ssl-log4j-properties socket-ssl-truststore)
fi
D="$(cd "$D" && pwd)"
cd "$(dirname "$0")"
HERE="$PWD"
API="$(ls "$D"/log4j-api-*.jar | head -1)"; CORE="$(ls "$D"/log4j-core-*.jar | head -1)"
OUT="$HERE/../output/reach-$L"; mkdir -p "$OUT" "$HERE/target"
WORK=$(mktemp -d "$HERE/target/work-XXXXXX")
cp src/main/java/TlsReach.java "$WORK/"
cd "$WORK"
javac -cp "$API:$CORE" TlsReach.java
keytool -genkeypair -alias server -keyalg RSA -keysize 2048 -validity 30 -dname "CN=localhost" \
  -ext "SAN=dns:localhost,ip:127.0.0.1" -storetype PKCS12 -keystore server.p12 -storepass changeit >/dev/null 2>&1
keytool -exportcert -alias server -keystore server.p12 -storepass changeit -file server.crt >/dev/null 2>&1
keytool -importcert -noprompt -alias test-ca -file server.crt -storetype PKCS12 -keystore trust.p12 -storepass changeit >/dev/null 2>&1
{
  echo "date: $(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "jars: $(basename "$API") $(basename "$CORE")"
  echo "sha256: $(shasum -a 256 "$API" | cut -d' ' -f1) $(basename "$API")"
  echo "sha256: $(shasum -a 256 "$CORE" | cut -d' ' -f1) $(basename "$CORE")"
  echo "java: $(java -version 2>&1 | head -1)"
  echo "events per run: $N, runs per setting: $RUNS"
  for setting in "${SETTINGS[@]}"; do
    for run in $(seq 1 "$RUNS"); do
      F="$OUT/$setting-run$run.txt"
      java -Xmx256m -cp "$API:$CORE:." TlsReach "$setting" "$HERE/src/main/resources" "$WORK/server.p12" "$WORK/trust.p12" "$N" 2>&1 \
        | head -c 20000 | sed "s|$HERE|.|g" > "$F" || true
      echo "run $run $(grep '^RESULT' "$F" || echo "RESULT missing for $setting") statusErrors=$(grep -c ' ERROR ' "$F" || true) sslConfigNull=$(grep -c 'because "sslConfig" is null' "$F" || true)"
    done
  done
} 2>&1 | tee "$OUT/result.txt"
