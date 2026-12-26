#!/bin/bash
set -uo pipefail
VERSION="${1:?usage: [BOOTS='2.7.18 3.5.16 4.2.0'] [EXTRA_BOOTS='4.0.3 ...'] run.sh <log4j 2.x.y release>}"
cd "$(dirname "$0")"
HERE="$PWD"
J8=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
J17="$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home"
BOOTS="${BOOTS-2.7.18 3.5.16 4.2.0}"
EXTRA_BOOTS="${EXTRA_BOOTS-4.0.0 4.0.3 4.0.4 4.0.10 4.1.3}"
OUT="$HERE/../output/$VERSION"
mkdir -p "$OUT" "$HERE/target"
BASE="file:$HERE/src/configs/cp/log4j2-spring.xml"
OVERRIDE="file:$HERE/src/configs/override.xml"
SWITCH=-Dlog4j2.disableCloudConfigLoggingSystem=true

classpath() {
  local boot="$1" deps="$HERE/target/classpath-$VERSION-boot$1.txt"
  if [ ! -s "$deps" ]; then
    JAVA_HOME="$J17" mvn -q -B -f "$HERE/pom.xml" -Pwith dependency:build-classpath -Dlog4j.version="$VERSION" -Dboot.version="$boot" -Dmdep.outputFile="$deps" > "$HERE/target/mvn-$boot.log" 2>&1 || { tail -c 3000 "$HERE/target/mvn-$boot.log"; return 1; }
  fi
  case "$(cat "$deps")" in *SNAPSHOT*) echo "a SNAPSHOT jar is on the class path" >&2; return 1 ;; esac
  local first="$HERE/target/classpath-$VERSION-boot$1-module-declared-first.txt"
  if [ ! -s "$first" ]; then
    JAVA_HOME="$J17" mvn -q -B -f "$HERE/pom-module-declared-first.xml" dependency:build-classpath -Dlog4j.version="$VERSION" -Dboot.version="$boot" -Dmdep.outputFile="$first" > "$HERE/target/mvn-$boot-first.log" 2>&1 || { tail -c 3000 "$HERE/target/mvn-$boot-first.log"; return 1; }
  fi
  DECLARED_FIRST="$(cat "$first")"
  MODULE="$(tr ':' '\n' < "$deps" | grep '/log4j-spring-boot/')"
  REST="$(tr ':' '\n' < "$deps" | grep -v '/log4j-spring-boot/' | paste -sd: -)"
  [ -n "$MODULE" ] && [ -n "$REST" ]
}

one() {
  local label="$1" jh="$2" cp="$3"; shift 3
  echo "-- $label"
  perl -e 'alarm 60; exec @ARGV' "$jh/bin/java" -Xmx256m "$@" 2>&1 \
    | head -c 200000 | grep -E 'RESULT|ERROR|WARN|Exception|Error' | grep -vE '^\s+at ' \
    | sed -e "s|$HERE|<repro>|g" -e "s|$HOME|~|g" -e 's/^[0-9-]\{10\}T[0-9:.,+Z-]* //' -e 's/with PID [0-9]*/with PID <pid>/' -e 's/ in [0-9.]* seconds (.*)/ in <t> seconds/' \
    | awk '!seen[$0]++' | head -30 | cut -c1-330
  echo "exit: ${PIPESTATUS[0]}"
}

cells() {
  local boot="$1" java="$2" mode="$3" full="$4" jh cp classes
  case "$java" in 8) jh="$J8" ;; 17) jh="$J17" ;; esac
  classes="$HERE/target/classes-$VERSION-boot$boot-java$java"
  case "$mode" in
    without) cp="$REST" ;;
    module-first) cp="$MODULE:$REST" ;;
    module-last) cp="$REST:$MODULE" ;;
  esac
  local with_cfg="$classes:$HERE/src/configs/cp:$cp" no_cfg="$classes:$cp"
  echo "== Spring Boot $boot, Java $java, log4j $VERSION, log4j-spring-boot: $mode =="
  one "A. log4j2-spring.xml on the class path, no profile" "$jh" x -cp "$with_cfg" repro.App
  [ "$full" = "yes" ] || { echo; return; }
  one "B. same, --spring.profiles.active=dev" "$jh" x -cp "$with_cfg" repro.App --spring.profiles.active=dev
  one "C1. --logging.config=<base>?override=<override> (composite through a Spring property), profile dev" "$jh" x -cp "$no_cfg" repro.App --spring.profiles.active=dev "--logging.config=$BASE?override=$OVERRIDE"
  one "C2. --log4j.configurationFile=<base>?override=<override> (Log4j property given as a Spring property), no logging.config, profile dev" "$jh" x -cp "$no_cfg" repro.App --spring.profiles.active=dev "--log4j.configurationFile=$BASE?override=$OVERRIDE"
  one "C3. --logging.config=<base> --logging.log4j2.config.override=<override> (Spring Boot's own composite property), profile dev" "$jh" x -cp "$no_cfg" repro.App --spring.profiles.active=dev "--logging.config=$BASE" "--logging.log4j2.config.override=$OVERRIDE"
  if [ "$mode" != "without" ]; then
    one "S. $SWITCH, log4j2-spring.xml on the class path, profile dev" "$jh" x "$SWITCH" -cp "$with_cfg" repro.App --spring.profiles.active=dev
  fi
  echo
}

declared_first() {
  local boot="$1" java="$2" jh classes="$HERE/target/classes-$VERSION-boot$1-java$2"
  case "$java" in 8) jh="$J8" ;; 17) jh="$J17" ;; esac
  echo "== Spring Boot $boot, Java $java, log4j $VERSION, log4j-spring-boot declared after the starters (pom.xml -Pwith), Maven's class path as resolved =="
  echo "position on Maven's class path: $(tr ':' '\n' < "$HERE/target/classpath-$VERSION-boot$boot.txt" | sed 's|.*/||' | grep -nE '^log4j-spring-boot-|^spring-boot-[0-9]' | paste -sd' ' -)"
  one "M. log4j2-spring.xml on the class path, profile dev" "$jh" x -cp "$classes:$HERE/src/configs/cp:$(cat "$HERE/target/classpath-$VERSION-boot$boot.txt")" repro.App --spring.profiles.active=dev
  echo
  echo "== Spring Boot $boot, Java $java, log4j $VERSION, log4j-spring-boot declared before spring-boot-starter in the pom (pom-module-declared-first.xml), Maven's class path as resolved =="
  echo "jars Maven left out compared with the module declared last: $(comm -23 <(tr ':' '\n' <<<"$MODULE:$REST" | sed 's|.*/||' | sort) <(tr ':' '\n' <<<"$DECLARED_FIRST" | sed 's|.*/||' | sort) | paste -sd' ' -)"
  one "D. log4j2-spring.xml on the class path, profile dev" "$jh" x -cp "$classes:$HERE/src/configs/cp:$DECLARED_FIRST" repro.App --spring.profiles.active=dev
  echo
}

build() {
  local boot="$1" java="$2" classes="$HERE/target/classes-$VERSION-boot$1-java$2"
  mkdir -p "$classes"
  if [ "$java" = "8" ]; then
    "$J8/bin/javac" -nowarn -cp "$MODULE:$REST" -d "$classes" "$HERE"/src/main/java/repro/App.java 2> "$HERE/target/javac-$boot-$java.log" || { head -c 3000 "$HERE/target/javac-$boot-$java.log"; return 1; }
  else
    "$J17/bin/javac" --release 17 -nowarn -cp "$MODULE:$REST" -d "$classes" "$HERE"/src/main/java/repro/App.java 2> "$HERE/target/javac-$boot-$java.log" || { head -c 3000 "$HERE/target/javac-$boot-$java.log"; return 1; }
  fi
  cp "$HERE/src/main/resources/application.properties" "$classes/"
}

for boot in $BOOTS; do
  classpath "$boot" || { echo "class path for Boot $boot failed"; continue; }
  case "$boot" in 2.*) javas="8 17" ;; *) javas="17" ;; esac
  for java in $javas; do
    build "$boot" "$java" || continue
    { for mode in without module-first module-last; do cells "$boot" "$java" "$mode" yes; done; declared_first "$boot" "$java"; } > "$OUT/boot-$boot-java$java.txt" 2>&1
    grep -cE '^-- ' "$OUT/boot-$boot-java$java.txt" | sed "s|^|boot $boot java $java cells: |"
  done
done
for boot in $EXTRA_BOOTS; do
  classpath "$boot" || { echo "class path for Boot $boot failed"; continue; }
  build "$boot" 17 || continue
  { for mode in module-first module-last; do cells "$boot" 17 "$mode" no; done; } > "$OUT/extra-boot-$boot-java17.txt" 2>&1
  grep -cE '^-- ' "$OUT/extra-boot-$boot-java17.txt" | sed "s|^|boot $boot java 17 cells: |"
done
