#!/usr/bin/env bash
set -euo pipefail
usage="usage: CATALINA_HOME=<Tomcat 11 directory> [RELOADS=3] reach.sh <log4j version> <runs> [cell ...]"
V="${1:?$usage}"; RUNS="${2:?$usage}"; shift 2
: "${CATALINA_HOME:?$usage}"
cd "$(dirname "$0")"
HERE="$PWD"
JH="${JH:-$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home}"
M2="$HOME/.m2/repository"
L4="$M2/org/apache/logging/log4j"
API="$L4/log4j-api/$V/log4j-api-$V.jar"
CORE="$L4/log4j-core/$V/log4j-core-$V.jar"
APPSERVER="$L4/log4j-appserver/$V/log4j-appserver-$V.jar"
WEB="$L4/log4j-jakarta-web/$V/log4j-jakarta-web-$V.jar"
JCL="$M2/commons-logging/commons-logging/1.4.0/commons-logging-1.4.0.jar"
PORT="${PORT:-18593}"; SPORT="${SPORT:-18594}"; RELOADS="${RELOADS:-3}"
OUT="$HERE/../output/reach-$V"
WORK="$HERE/target/reach-work"
ALL="sys-norelease sys-release syswebinf-norelease syswebinf-release sysweb-norelease sysweb-release common-norelease common-release commonweb-norelease commonweb-release sysbasic-norelease sysbasic-release webinf-norelease webinf-release sys-nologcall"
CELLS="${*:-$ALL}"
export JAVA_HOME="$JH"
tilde() { sed "s|$HOME|~|g"; }

mkdir -p "$OUT" "$WORK/classes"
"$JH/bin/javac" -J-Xmx256m -nowarn --release 17 -cp "$CATALINA_HOME/lib/servlet-api.jar:$JCL" -d "$WORK/classes" reach/src/reach/*.java

war() {
  local arrangement=$1 release=$2 dir="$WORK/war-$1-$2"
  rm -rf "$dir"; mkdir -p "$dir/WEB-INF/lib" "$dir/WEB-INF/classes"
  cp -R "$WORK/classes/." "$dir/WEB-INF/classes/"
  cp "reach/conf/web-$release.xml" "$dir/WEB-INF/web.xml"
  cp "$JCL" "$dir/WEB-INF/lib/"
  if [ "$arrangement" = webinf ] || [ "$arrangement" = syswebinf ]; then
    cp "$API" "$CORE" "$dir/WEB-INF/lib/"
    cp reach/conf/log4j2.xml "$dir/WEB-INF/classes/"
  fi
  (cd "$dir" && "$JH/bin/jar" -J-Xmx256m --create --file "$WORK/app-$arrangement-$release.war" .)
}

manager() { curl -s -m 60 -u reach:reach "http://127.0.0.1:$PORT/manager/text/$1" | head -c 2000; }
get() { curl -s -m 30 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$PORT/app/$1"; }
histogram() { "$JH/bin/jcmd" "$1" GC.class_histogram 2>&1 | grep -E 'ParallelWebappClassLoader$|Log4jApiLogFactory\$LogAdapter$|log4j\.core\.LoggerContext$' || true; }
instances() { echo "$1" | awk -v c="$2" '$4 ~ c"$" {n+=$2} END {print n+0}'; }

one_run() {
  local cell=$1 run=$2 arrangement=${1%%-*} mode=${1##*-} release path=log
  local base="$WORK/base-$cell-$run" opts="-Xmx256m"
  case "$mode" in nologcall) release=norelease; path=plain ;; *) release=$mode ;; esac
  rm -rf "$base"; mkdir -p "$base"/{bin,conf,lib,logs,temp,work,webapps,log4j}
  cp -R "$CATALINA_HOME/conf/." "$base/conf/"
  cp -R "$CATALINA_HOME/webapps/manager" "$base/webapps/manager"
  sed -i '' -e "s/port=\"8005\"/port=\"$SPORT\"/" -e "s/port=\"8080\"/port=\"$PORT\"/" "$base/conf/server.xml"
  printf '%s\n' '<?xml version="1.0" encoding="UTF-8"?>' '<tomcat-users xmlns="http://tomcat.apache.org/xml" version="1.0">' '  <user username="reach" password="reach" roles="manager-script"/>' '</tomcat-users>' > "$base/conf/tomcat-users.xml"
  case "$arrangement" in
    sys|sysbasic|syswebinf|sysweb)
      cp "$API" "$CORE" "$APPSERVER" reach/conf/log4j2.xml "$base/log4j/"
      echo 'CLASSPATH="$CATALINA_BASE/log4j/*:$CATALINA_BASE/log4j/"' > "$base/bin/setenv.sh"
      [ "$arrangement" != sysweb ] || cp "$WEB" "$base/lib/"
      [ "$arrangement" != sysbasic ] || opts="$opts -Dlog4j2.contextSelector=org.apache.logging.log4j.core.selector.BasicContextSelector" ;;
    common) cp "$API" "$CORE" reach/conf/log4j2.xml "$base/lib/" ;;
    commonweb) cp "$API" "$CORE" "$WEB" reach/conf/log4j2.xml "$base/lib/" ;;
    webinf) ;;
    *) echo "unknown cell $cell" >&2; exit 2 ;;
  esac
  war "$arrangement" "$release"
  cp "$WORK/app-$arrangement-$release.war" "$base/webapps/app.war"
  export CATALINA_BASE="$base" CATALINA_PID="$base/temp/catalina.pid" CATALINA_OPTS="$opts" CATALINA_OUT="$base/logs/catalina.out"
  "$CATALINA_HOME/bin/catalina.sh" start > "$base/logs/start.txt" 2>&1
  local code=000 tries=0
  while [ "$code" != 200 ] && [ $tries -lt 120 ]; do code=$(get "$path?n=0" || true); tries=$((tries+1)); [ "$code" = 200 ] || sleep 0.5; done
  local pid; pid=$(cat "$CATALINA_PID")
  echo "## cell=$cell run=$run · $(date '+%Y-%m-%d %H:%M:%S %Z') · first GET /app/$path: $code"
  echo "factory: $(curl -s -m 30 "http://127.0.0.1:$PORT/app/$path?n=factory" | head -c 200)"
  for i in $(seq 1 "$RELOADS"); do
    echo "reload $i: $(manager 'reload?path=/app') · GET /app/$path: $(get "$path?n=$i")"
  done
  echo "undeploy: $(manager 'undeploy?path=/app')"
  local leaks; leaks=$(manager 'findleaks?statusLine=true' | tr '\n' ' ')
  echo "findleaks: $leaks"
  histogram "$pid" > /dev/null
  local h; h=$(histogram "$pid")
  echo "$h"
  local loaders adapters events
  loaders=$(( $(instances "$h" ParallelWebappClassLoader) - 1 ))
  adapters=$(instances "$h" 'LogAdapter')
  events=$(grep -c 'REACH4593 reach.LogServlet request' "$base/logs/reach.log" 2>/dev/null || true)
  "$CATALINA_HOME/bin/catalina.sh" stop 10 -force > "$base/logs/stop.txt" 2>&1 || true
  head -c 20000 "$base/logs/catalina.out" | tilde > "$OUT/$label/catalina-run-$run.txt" 2>/dev/null || true
  echo "RESULT cell=$label run=$run reloads=$RELOADS events=${events:-0} undeployedWebappLoadersAlive=$loaders logAdaptersAlive=$adapters"
  rm -rf "$base"
}

for cell in $CELLS; do
  label="$cell"; [ "$RELOADS" = 3 ] || label="$cell-reloads$RELOADS"
  mkdir -p "$OUT/$label"
  {
    echo "#### $label · Log4j $V · $(uname -srm)"
    echo "#### java: $("$JH/bin/java" -version 2>&1 | head -1)"
    echo "#### tomcat: $("$CATALINA_HOME/bin/catalina.sh" version 2>/dev/null | grep 'Server number')"
    for f in "$API" "$CORE" "$APPSERVER" "$WEB" "$JCL" "$CATALINA_HOME/lib/catalina.jar"; do
      echo "sha256 $(shasum -a 256 "$f" | cut -d' ' -f1)  $(basename "$f")"
    done
    for run in $(seq 1 "$RUNS"); do one_run "$cell" "$run"; done
  } 2>&1 | tilde | head -c 60000 | tee "$OUT/$label/result.txt"
done
grep -h '^RESULT' "$OUT"/*/result.txt | tilde > "$OUT/summary.txt"
