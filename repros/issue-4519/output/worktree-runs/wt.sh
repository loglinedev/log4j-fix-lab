#!/bin/bash
LBL="$1"; shift
cd "$HOME/apache/log4j-wt/pr4523" || exit 2
TC="$HOME/apache/log4j-fix-lab/repros/issue-4519/log4j-issue-4519-repro/target/toolchains.xml"
L="/tmp/work/pr4523/wt-$LBL.log"
T="${TESTSEL--Dtest=org.apache.logging.log4j.util.internal.SerializationUtilTest -Dsurefire.failIfNoSpecifiedTests=false}"
if [ "${NOCI:-}" = 1 ]; then unset CI; else export CI=true; fi
JAVA_HOME="$HOME/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home" ./mvnw -t "$TC" -B -ntp -DtrimStackTrace=false -pl log4j-api-test -am verify $T "$@" 2>&1 | head -c 8000000 > "$L"
echo "== $LBL (CI=${CI:-unset}) $T $*"
awk '/@ log4j-api-test ---/{p=1} p' "$L" | grep -E -- '--- (surefire|failsafe):|Toolchain in|Tests run:|BUILD|ERROR\] +[A-Za-z]+Test\.|ERROR\] Failed to execute|ERROR\] No tests|Expecting|There are test failures' | cut -c1-230 | head -40
grep -E 'BUILD|No tests matching|ERROR\] Failed to execute' "$L" | cut -c1-300 | head -4
