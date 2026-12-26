#!/bin/bash
set -euo pipefail
VERSION="${1:?usage: [JAVA=8|17|22] [JAR_DIR=dir] [EXTRA_CP=jars] [CONFIGS='a.xml b.xml driver'] run.sh <2.x.y release | label for the jars in JAR_DIR>}"
cd "$(dirname "$0")"
HERE="$PWD"
JAVA="${JAVA:-17}"
case "$JAVA" in
  8) JH=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home ;;
  17) JH="$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home" ;;
  22) JH="$HOME/Library/Java/JavaVirtualMachines/temurin-22.0.2/Contents/Home" ;;
  *) echo "JAVA must be 8, 17 or 22" >&2; exit 2 ;;
esac
J17="$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home"
OUT="$HERE/../output/$VERSION/java$JAVA"
CLASSES="$HERE/target/classes-$VERSION-java$JAVA"
mkdir -p "$OUT" "$CLASSES" "$HERE/target"

if [ -n "${JAR_DIR:-}" ]; then
  COUNT=$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | wc -l | tr -d ' ')
  [ "$COUNT" = "3" ] || { echo "JAR_DIR must hold exactly the log4j-api, log4j-core and log4j-cassandra jars, found $COUNT" >&2; exit 2; }
  [ -s "$JAR_DIR/deps.txt" ] || { echo "JAR_DIR/deps.txt (third-party class path) is missing" >&2; exit 2; }
  CP="$(find "$JAR_DIR" -maxdepth 1 -name 'log4j-*.jar' | sort | tr '\n' ':')$(cat "$JAR_DIR/deps.txt")"
else
  DEPS="$HERE/target/classpath-$VERSION.txt"
  if [ ! -s "$DEPS" ]; then
    JAVA_HOME="$J17" mvn -q -B -f "$HERE/pom.xml" dependency:build-classpath -Dlog4j.version="$VERSION" -Dmdep.outputFile="$DEPS" > "$HERE/target/mvn-$VERSION.log" 2>&1 || { tail -c 3000 "$HERE/target/mvn-$VERSION.log"; exit 1; }
  fi
  CP="$(cat "$DEPS")"
  case "$CP" in *SNAPSHOT*) echo "a SNAPSHOT jar is on the release class path" >&2; exit 2 ;; esac
fi

"$J17/bin/javac" --release 8 -nowarn -cp "$CP" -d "$CLASSES" "$HERE"/src/main/java/repro/*.java 2> "$HERE/target/javac.log" || { head -c 4000 "$HERE/target/javac.log"; exit 1; }
if [ -n "${EXTRA_CP:-}" ]; then
  CP="$CP:$EXTRA_CP"
fi
JVM_ARGS=(-Djava.security.properties="$HERE/src/main/resources/dns-cache.security" -Dslf4j.internal.verbosity=ERROR)
case "$JAVA" in
  8)
    "$JH/bin/javac" -nowarn -XDignore.symbol.file -cp "$CLASSES" -d "$CLASSES" "$HERE"/src/java8/repro/*.java 2> "$HERE/target/javac8.log" || { head -c 4000 "$HERE/target/javac8.log"; exit 1; }
    mkdir -p "$CLASSES/META-INF/services"
    cp "$HERE"/src/java8-services/META-INF/services/* "$CLASSES/META-INF/services/"
    JVM_ARGS+=(-Dsun.net.spi.nameservice.provider.1=dns,table "-Drepro.resolverPath=sun.net.spi.nameservice.NameService provider (in-process table)")
    ;;
  17)
    JVM_ARGS+=(-Djdk.net.hosts.file="$HERE/target/hosts-$VERSION" "-Drepro.resolverPath=-Djdk.net.hosts.file rewritten by the test")
    ;;
  22)
    "$JH/bin/javac" --release 18 -nowarn -cp "$CLASSES" -d "$CLASSES" "$HERE"/src/java18/repro/*.java 2> "$HERE/target/javac18.log" || { head -c 4000 "$HERE/target/javac18.log"; exit 1; }
    mkdir -p "$CLASSES/META-INF/services"
    cp "$HERE"/src/java18-services/META-INF/services/* "$CLASSES/META-INF/services/"
    JVM_ARGS+=("-Drepro.resolverPath=java.net.spi.InetAddressResolverProvider (in-process table)")
    ;;
esac

for CONFIG in ${CONFIGS:-$(cd "$HERE/src/configs" && ls | grep -v kafka) driver}; do
  NAME="${CONFIG%.xml}"
  WORK="$HERE/target/work/$VERSION/java$JAVA/$NAME"
  mkdir -p "$WORK"
  if [ "$CONFIG" = "driver" ]; then
    ARGS=(driver)
  else
    ARGS=("$HERE/src/configs/$CONFIG" "$WORK")
  fi
  {
    echo "== $CONFIG on $VERSION, java $JAVA =="
    perl -e 'alarm 90; exec @ARGV' "$JH/bin/java" "${JVM_ARGS[@]}" -cp "$CLASSES:$CP" repro.Repro "${ARGS[@]}" 2>&1 \
      | grep -vE '^\s+at |^\s+\.\.\. [0-9]+ more' | head -c 60000 | sed -e "s|$WORK|<work>|g" -e "s|$HERE|<repro>|g" -e 's/:[0-9]\{5\}/:<port>/g' -e 's/^[0-9-]\{10\}T[0-9:.,+Z-]* //' | cut -c1-420
    echo "exit: ${PIPESTATUS[0]}"
    echo
  } > "$OUT/$NAME.txt" 2>&1 || true
  cat "$OUT/$NAME.txt"
done
