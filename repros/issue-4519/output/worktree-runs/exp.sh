#!/bin/bash
S=/tmp/work/pr4523
cd "$HOME/apache/log4j-wt/pr4523" || exit 2
POM=log4j-api-test/pom.xml
T=log4j-api-test/src/test/java/org/apache/logging/log4j/util/internal/SerializationUtilTest.java
M=log4j-api/src/main/java/org/apache/logging/log4j/util/internal/SerializationUtil.java
IT=log4j-api-test/src/test/java/org/apache/logging/log4j/util/java9/SerializationUtilJava9IT.java
restore() { git checkout -- $POM $T $M; [ -f $IT ] && rm $IT; git status --short; }
base() { git show origin/2.x:$POM > $POM; git show origin/2.x:$T > $T; }
flip() { perl -0pi -e 's/isInstanceOf\(InvalidClassException\.class\)/isInstanceOf(IllegalStateException.class)/' $T; git diff --stat -- $T | tail -1; }
for E in "$@"; do
case $E in
W0) $S/wt.sh W0-head-control ;;
W1) flip; $S/wt.sh W1-head-flip ;;
W2) base; flip; $S/wt.sh W2-base-flip ;;
W3) perl -ni -e 'print unless /^\s*copyObjectInputFilter\(in, ois\);/' $M; git diff --stat -- $M | tail -1; $S/wt.sh W3-head-nocopy ;;
W4) base; perl -ni -e 'print unless /^\s*copyObjectInputFilter\(in, ois\);/' $M; $S/wt.sh W4-base-nocopy ;;
W5) perl -0pi -e 's/          <execution>\n            <id>default-test<\/id>.*?<\/execution>\n//s' $POM; git diff --stat -- $POM | tail -1; $S/wt.sh W5-head-no-default-override; NOCI=1 $S/wt.sh W5-head-no-default-override-local ;;
W6) perl -ni -e 'print unless /reportNameSuffix/' $POM; git diff --stat -- $POM | tail -1; $S/wt.sh W6-head-no-suffix; ls log4j-api-test/target/surefire-reports | grep SerializationUtil; grep -o 'tests="[0-9]*"' log4j-api-test/target/surefire-reports/TEST-org.apache.logging.log4j.util.internal.SerializationUtilTest.xml | head -1 ;;
W7) perl -0pi -e 's/    \@Tag\("serialization"\)\n//' $T; git diff --stat -- $T | tail -1; $S/wt.sh W7-head-one-tag ;;
W8) base; cp $S/SerializationUtilJava9IT.java $IT; $S/wt.sh W8-alt-failsafe ;;
W9) base; perl -0pi -e 's/(          <excludedGroups>performance,smoke<\/excludedGroups>\n        <\/configuration>\n)/$1        <executions>\n          <execution>\n            <id>test-build-jdk<\/id>\n            <goals>\n              <goal>test<\/goal>\n            <\/goals>\n            <configuration>\n              <reportNameSuffix>build-jdk<\/reportNameSuffix>\n            <\/configuration>\n          <\/execution>\n        <\/executions>\n/' $POM; git diff --stat -- $POM | tail -1; TESTSEL="" $S/wt.sh W9-alt-whole-suite-twice; grep -E 'Total time|Tests run: [0-9]+, Failures: [0-9]+, Errors: [0-9]+, Skipped: [0-9]+ *$' $S/wt-W9-alt-whole-suite-twice.log ;;
W10) perl -pi -e 's/\@Tag\("serialization"\)/\@Tag("build-jdk")/' $T; perl -pi -e 's/performance,smoke,serialization/performance,smoke,build-jdk/; s/<id>test-serial-filter<\/id>/<id>test-build-jdk<\/id>/; s/<groups>serialization<\/groups>/<groups>build-jdk<\/groups>/; s/<reportNameSuffix>serial-filter</<reportNameSuffix>build-jdk</' $POM; git diff --stat -- $POM $T | tail -1; $S/wt.sh W10-rename; NOCI=1 $S/wt.sh W10-rename-local ;;
W11) TESTSEL="-Dtest=org.apache.logging.log4j.util.StringsTest" NOCI=1 $S/wt.sh W11-head-dtest-noflag; base; TESTSEL="-Dtest=org.apache.logging.log4j.util.StringsTest" NOCI=1 $S/wt.sh W11-base-dtest-noflag ;;
W12) perl -0pi -e 's/(.*)    \@Tag\("serialization"\)\n/$1/s' $T; git diff -U0 -- $T | grep '^[-+@]' | tail -2; $S/wt.sh W12-head-second-tag-removed ;;
W13) perl -ni -e 'print unless /<groups>serialization<\/groups>/' $POM; git diff --stat -- $POM | tail -1; $S/wt.sh W13-head-no-groups ;;
esac
restore
done
echo ALLDONE
