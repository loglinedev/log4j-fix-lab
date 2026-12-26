# PR #4415 — Restore PropertyChangeListener registration (`main`)

https://github.com/apache/logging-log4j2/pull/4415 · merged 2026-10-21 as `c02b2aa694` · run 2026-12-04 (IST) · no linked issue, so there is no `issue-<N>` folder for it

**Verdict: the fix works. Micrometer's `Log4j2Metrics` (compiled against Log4j Core 2) fails with `NoSuchMethodError` on 3.0.0-beta3 and binds, counts and follows a reconfiguration on `origin/main` `f8fe2dedd2`, the same as on 2.26.1. Without the `java.desktop` module, `origin/main` still starts and reconfigures (2.26.1 does not start), but `LoggerContext.class.getMethods()` now throws `NoClassDefFoundError`, which 3.0.0-beta3 did not.**

## What is run

`log4j-pr-4415-repro`, two programs, both started with the real configuration file `workout-A.xml` (`-Dlog4j.configuration.location` for 3.x, `-Dlog4j2.configurationFile` for 2.x; both are passed, each line reads its own) and reconfigured to `workout-B.xml` with `LoggerContext.setConfigLocation`. The console pattern starts with `A|` or `B|` and the configurations are named `workout-A` / `workout-B`, so a line counts only when the real configuration produced it: the default configuration can print neither the prefix nor the `DEBUG` line of `workout.child`.

- **S1 `MicrometerRepro`**: `micrometer-core` 1.18.0 from Maven Central, unmodified. `new Log4j2Metrics().bindTo(registry)`, four events, reconfigure, four events; prints the `log4j2.events` counters before and after, and the property-change events a directly registered listener received.
- **S2 `NoDesktopRepro`**: the same classpath, JVM started with `--limit-modules` listing every module except `java.desktop`. Checks that Core starts, logs, reconfigures, that `LoggerContext.class.getMethods()` answers, and what `addPropertyChangeListener` does.

## Commands

```bash
cd log4j-pr-4415-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3
~/apache/log4j-wt/mvn1 ./run.sh main-f8fe2dedd2 $PWD/target/jars/main-f8fe2dedd2
```

`run.sh <version>` takes `log4j-core` and what it depends on from Maven Central. `run.sh <label> <jar dir>` takes the 3.0.0-beta3 classpath and replaces every `log4j-*` jar that the directory holds.

`target/jars/main-f8fe2dedd2/` holds `log4j-core`, `log4j-plugins` and `log4j-kit` 3.0.0-SNAPSHOT built from `origin/main` `f8fe2dedd2`, and `log4j-api-2.26.1.jar` (the version `main`'s `pom.xml` pins). To rebuild: in a checkout of that commit, `./mvnw clean -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.LoggerUpdateTest -Dsurefire.failIfNoSpecifiedTests=false`, then copy the three jars from `log4j-core/target`, `log4j-plugins/target`, `log4j-kit/target`. The PR head `06cbc6dbef` was not kept as jars: `LoggerContext.java`, `LegacyPropertyChangeSupport.java` and `log4j-core/pom.xml` are byte-identical between the merge commit and `f8fe2dedd2`.

3.0.0-beta3 is the newest 3.x release on Maven Central; `c02b2aa694` is in no tag.

## Results

| | 2.26.1 | 3.0.0-beta3 | `origin/main` `f8fe2dedd2` |
|---|---|---|---|
| S1 `Log4j2Metrics.bindTo` | ok | **`NoSuchMethodError: LoggerContext.addPropertyChangeListener(java.beans.PropertyChangeListener)`** | ok |
| S1 counters after 4 events on A | debug=1 info=1 warn=1 error=1 | the same (the filters were added before the listener call failed) | debug=1 info=1 warn=1 error=1 |
| S1 counters after 4 more events on B | debug=2 info=3 warn=2 error=1 | **unchanged: debug=1 info=1 warn=1 error=1** | debug=2 info=3 warn=2 error=1 |
| S1 events seen by a direct listener | 3: B→B, B→B, A→B | none (`NoSuchMethodError`) | 3: B→B, B→B, A→B |
| S2 Core starts without `java.desktop` | **no: `NoClassDefFoundError: java/beans/PropertyChangeEvent`** | yes | yes |
| S2 reconfiguration A → B | — | ok | ok |
| S2 `LoggerContext.class.getMethods()` | — | 71 methods | **`NoClassDefFoundError: java/beans/PropertyChangeListener`** |
| S2 `addPropertyChangeListener` | — | `NoClassDefFoundError` (linking the caller) | `NoClassDefFoundError`, as the Javadoc says |

All eight log lines came out with the right prefix on every build (`A|…a1–a4`, `B|…b1–b4`, `workout.child` at `DEBUG`), so the real configuration was the one in use each time.

Outputs: `output/<label>/result.txt`, full text in `S1.txt` and `S2.txt` in the stamp folder beside it.

## Notes

- One reconfiguration produces three events, two of them with the old and the new value the same. 2.26.1 does the same; the restore keeps that.
- On 3.0.0-beta3 Micrometer's counters stop after a reconfiguration because its filter is never added to the new configuration.
