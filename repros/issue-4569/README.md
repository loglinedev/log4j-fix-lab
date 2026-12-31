# Issue #4569 — Log4j 1 bridge: `resetConfiguration()` stops the logger context

**Reach on the released 2.26.1 jars: a logger obtained before `LogManager.resetConfiguration()` writes nothing afterwards, 5 of 5 runs, with every documented way of configuring the bridge.**
**Fixed on `2.x` by #4571 (`3f259a78c5`). No release contains the fix yet, so no fixed release was run here.**

Issue: https://github.com/apache/logging-log4j2/issues/4569 · PR: https://github.com/apache/logging-log4j2/pull/4571
Issue description: #4569 · last edited: not read (the skill's call is a GraphQL POST, and this pass was limited to GET)
Run on 2026-12-29, macOS, Darwin arm64, `openjdk version "17.0.14" 2025-01-21`.

The first repro of this defect, six call sequences on 1.2.17, 2.26.1 and the fix branch, is in
`../finding-log4j1-reset-configuration-stops-context/` and `../pr-4571/`. This folder adds the run through
configuration files. Written by hand in the standard layout: `oss run repro` was not used.

## Layout

- `log4j-issue-4569-repro/src/main/java/repro/Reach.java`: Log4j 1 public API only (`Logger`, `LogManager`, `BasicConfigurator`, `PropertyConfigurator`, `DOMConfigurator`), compiled once against `log4j:log4j:1.2.17`
- `log4j-issue-4569-repro/config/`: `log4j1.properties`, `log4j1-reset-key.properties` (the same plus `log4j.reset=true`), `log4j1.xml`, `log4j2.xml`; each has one file appender writing `out.log` and the root logger at `DEBUG`
- `log4j-issue-4569-repro/reach.sh <version>`: every cell in its own JVM, `RUNS` times (default 5), `-Xmx256m`
- `output/reach-<version>/`: `results.txt`, `jars.txt`, one log per run with the JVM output and the content of `out.log`

## Real configuration, settings (2026-12-29)

```bash
cd ~/loglinedev/log4j-fix-lab/repros/issue-4569/log4j-issue-4569-repro
~/apache/log4j-wt/mvn1 ./reach.sh 2.26.1 2>&1 | head -c 20000
~/apache/log4j-wt/mvn1 ./reach.sh 1.2.17 2>&1 | head -c 20000
```

Jars, from `~/.m2/repository`:

| File | `shasum -a 256` |
|---|---|
| `log4j-api-2.26.1.jar` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-1.2-api-2.26.1.jar` | `6f063c9c533788cb548d88ddb4bc7c59fbdb830182fc23d19e8d16ed0d8e2986` |
| `log4j-1.2.17.jar` (baseline) | `1d31696445697720527091754369082a6651bd49781b6005deb94e56753406f9` |

Each run obtains the logger `repro.early`, does the step in the second column, logs one `DEBUG` line through
`repro.early` and one through a logger obtained afterwards (`repro.late`), and lets the JVM end. The script then
reads `out.log`. No test hook, no sleep, no call into an internal class. A cell is `early / late`: in how many
of 5 runs each line was in the file. The reporter's row reads the console instead and has no late logger.

| Setting (JVM property, startup configuration) | Step in code | Log4j 1.2.17 | `log4j-1.2-api` 2.26.1 | First release with the fix |
|---|---|---|---|---|
| `reporter`: `-Dlog4j1.compatibility=true`, the issue's snippet unchanged | `LogManager.resetConfiguration()`, `PropertyConfigurator.configure(Properties)` with a `ConsoleAppender` | 5 | **0** | not run: no release contains `3f259a78c5` |
| `compat-reset-configure`: `-Dlog4j1.compatibility=true` | `LogManager.resetConfiguration()`, `PropertyConfigurator.configure("log4j1.properties")` | 5 / 5 | **0** / 5 | not run: same |
| `compat-basic-reset-configure`: `-Dlog4j1.compatibility=true` | `BasicConfigurator.resetConfiguration()`, then the same `configure` | 5 / 5 | **0** / 5 | not run: same |
| `compat-reset-key-file`: `-Dlog4j1.compatibility=true` | `PropertyConfigurator.configure("log4j1-reset-key.properties")`, no reset call | 5 / 5 | **0** / **0** | not run: same |
| `compat-reset-dom-configure`: `-Dlog4j1.compatibility=true` | `LogManager.resetConfiguration()`, `DOMConfigurator.configure("log4j1.xml")` | 5 / 5 | **0** / 5 | not run: same |
| `compat-classpath-startup-reset-configure`: `-Dlog4j1.compatibility=true`, `log4j.properties` on the classpath | `LogManager.resetConfiguration()`, `PropertyConfigurator.configure("log4j1.properties")` | 5 / 5 | **0** / 5 | not run: same |
| `compat-classpath-startup-reset-key`: `-Dlog4j1.compatibility=true`, `log4j.properties` with `log4j.reset=true` on the classpath | none | 5 / 5 | 5 / 5 | not run: same |
| `l1config-startup-reset-only`: `-Dlog4j.configuration=file:…/log4j1.properties` | `LogManager.resetConfiguration()` | 0 / 0 | 0 / 5 | not run: same |
| `l1config-startup-reset-key`: `-Dlog4j.configuration=file:…/log4j1-reset-key.properties` | none | 5 / 5 | 5 / 5 | not run: same |
| `l1config-startup-reset-configure`: `-Dlog4j.configuration=file:…/log4j1.properties` | `LogManager.resetConfiguration()`, `PropertyConfigurator.configure("log4j1.properties")` | 5 / 5 | **0** / 5 | not run: same |
| `l2config-reset-only`: `-Dlog4j2.configurationFile=log4j2.xml` | `LogManager.resetConfiguration()` | not run: a Log4j 2 file does not apply | **0** / 5 | not run: same |
| `l2config-reset-configure`: `-Dlog4j2.configurationFile=log4j2.xml` | `LogManager.resetConfiguration()`, `PropertyConfigurator.configure("log4j1.properties")` | not run: a Log4j 2 file does not apply | **0** / 5 | not run: same |
| `control-l2config-no-reset`: `-Dlog4j2.configurationFile=log4j2.xml` | none | not run: a Log4j 2 file does not apply | 5 / 5 | not run: same |
| `workaround-compat-configure-no-reset`: `-Dlog4j1.compatibility=true` | `PropertyConfigurator.configure("log4j1.properties")`, no reset call and no `log4j.reset` key | 5 / 5 | 5 / 5 | not run: same |
| `workaround-compat-reset-configure-refetch`: `-Dlog4j1.compatibility=true` | reset, `configure`, then `Logger.getLogger("repro.early")` again | 5 / 5, re-fetched 5 | **0** / 5, re-fetched 5 | not run: same |

What the table shows on 2.26.1:

- Every row where the code calls `resetConfiguration()` leaves the early logger silent, with `log4j1.compatibility` on, with `log4j.configuration` alone, and with a plain Log4j 2 configuration file.
- `log4j.reset=true` loses only when the file goes through `PropertyConfigurator.configure`. Then the late logger is silent too and `out.log` is empty. The same key in a startup file (classpath or `log4j.configuration`) lost nothing.
- `l1config-startup-reset-only` is not a loss against Log4j 1: 1.2.17 writes neither line after a reset with no new configuration.
- Two things avoided the loss, both a change in the calling code: leaving the reset out (5 / 5), and fetching the logger again after the reset (the re-fetched logger wrote 5 of 5, the object held from before wrote 0). No JVM property or configuration file setting in the table avoided it once the reset is called.

Earlier fix runs, not repeated in this pass: `../pr-4571/output/` holds the six call sequences on the PR heads `12bb3c4b13` and `950588d38d`. The merged commit `3f259a78c5` was not built or run here.
