# Issue #2655 — `ProviderUtil.lazyInit` hangs indefinitely (OSGi, no provider bundle started)

**Verdict: reproduced on 2.23.1 (the reporter's version) and on 2.26.1.** In an OSGi framework, when the `log4j-api` bundle has been started on the framework's start-level thread and no Log4j provider bundle is `ACTIVE`, the first `LogManager` call from another thread parks in `ProviderUtil.lazyInit` and does not return (5 of 5 runs, and one 120 s run per version). On 2.23.1 the parked stack has the reporter's frames: `ProviderUtil.lazyInit(ProviderUtil.java:151)`, `ProviderUtil.hasProviders(ProviderUtil.java:138)`, `LogManager.<clinit>(LogManager.java:89)`.
**Workaround, run on 2.26.1:** a started provider bundle (`log4j-core`, `log4j-to-slf4j` or `log4j-to-jul`): 5 of 5 runs return in every mode.

Issue: https://github.com/apache/logging-log4j2/issues/2655
Issue description: #2655 · last edited never
Run on 2026-12-29, macOS 27.0.1, arm64, `openjdk version "17.0.14" 2025-01-21`.

## The reporter's input

The issue gives: Log4j 2.23.1, Windows 10, JustJ 17.0.10 and Temurin 21.0.3, an Eclipse plugin that uses Apache POI, "the OSGi framework is the one bundled with Eclipse 2024-03", no `log4j-core` in the plugins, and a thread dump (https://github.com/user-attachments/files/15815945/threaddump2.txt) with `main` parked in `ProviderUtil.lazyInit` and a `Start Level: Equinox Container` thread.

Not given, so not reproduced: the Eclipse installation and its bundle list, the plugin, the POI bundle, the `org.eclipse.osgi` build, and how each bundle is marked to start. Not run: Windows, JDK 21, Apache POI.

## Layout

- `log4j-issue-2655-repro/src/main/java/OsgiReach.java`: launcher on the OSGi launch API (`FrameworkFactory`, `Framework.init()`, `installBundle`, `Bundle.start`, `Framework.start()`). A daemon thread prints the parked threads and the lock owner (`ThreadMXBean`) when the call has not returned after the timeout
- `log4j-issue-2655-repro/src/client/java/repro/client/ClientActivator.java`: the client bundle (`Import-Package: org.osgi.framework,org.apache.logging.log4j`). It calls `LogManager.getLogger("repro.client")` and logs one event, either from its `BundleActivator` or from a `Runnable` service that the launcher's `main` thread runs. It stands in for the POI call of the report (`IOUtils.<clinit>` → `LogManager.<clinit>`)
- `log4j-issue-2655-repro/reach.sh <log4j version> <felix|equinox> <direct|startlevel> <setting|all> [runs] [timeout seconds] [label suffix]`
  - `direct`: the bundles are started by `Framework.start()`
  - `startlevel`: the bundles sit at start level 4, the framework begins at 1, and the launcher calls `FrameworkStartLevel.setStartLevel(4)` and waits for the event
  - Every `javac`, `jar` and `java` call goes through `~/apache/log4j-wt/mvn1` with `-Xmx256m`, output cut at 20000 bytes
- `output/reach-<version>/<framework>-<direct|startlevel>-<setting>/run-<n>.txt`

Written by hand: `oss run repro` scaffolds a config matrix on a class path, and this case needs an OSGi framework and bundles.

No test hook, no sleep in the path to the defect, no call into a Log4j internal class. The released jars are installed as bundles with their own manifests (`Bundle-Activator: org.apache.logging.log4j.util.Activator`, `Bundle-ActivationPolicy: lazy`).

## Real configuration, settings (2026-12-29)

```bash
cd log4j-issue-2655-repro
bash -n reach.sh
for v in 2.26.1 2.23.1; do for fw in equinox felix; do for r in startlevel direct; do ./reach.sh $v $fw $r all 5 8; done; done; done
for v in 2.26.1 2.23.1; do ./reach.sh $v equinox startlevel api-started-main 1 120 -120s; done
```

Jars (`shasum -a 256`):

| Jar | From | SHA-256 |
|---|---|---|
| `log4j-api-2.26.1.jar` | `~/.m2/repository` | `f1810a4704ccce019d02bba029dc02a4f2ac0c997f647b465e7d409c1927f822` |
| `log4j-core-2.26.1.jar` | `~/.m2/repository` | `2ec8c3bf5a6d7c89be8620116a2fc973f7dda1ad0261ad393c4d4726edfd3dcb` |
| `log4j-to-slf4j-2.26.1.jar` | `~/.m2/repository` | `6b10bc838a3c773b3fd02979c7ef4e7a443371fa89bda4415d89099bbee224df` |
| `log4j-to-jul-2.26.1.jar` | `~/.m2/repository` | `62e83ee92ce19989df67aa093b384742b0645042ba0cf719e2639781e1941331` |
| `log4j-api-2.23.1.jar` | `~/.m2/repository` | `92ec1fd36ab3bc09de6198d2d7c0914685c0f7127ea931acc32fd2ecdd82ea89` |
| `log4j-core-2.23.1.jar` | `~/.m2/repository` | `7079368005fc34f56248f57f8a8a53361c3a53e9007d556dbc66fc669df081b5` |
| `log4j-to-slf4j-2.23.1.jar` | Maven Central, into `target/jars/` (SHA-1 matches the `.sha1` file) | `7937a84055156910234e3b42868f55e68ff4b7becbb6ffd10146f72f5bf54dd5` |
| `log4j-to-jul-2.23.1.jar` | Maven Central, into `target/jars/` (SHA-1 matches the `.sha1` file) | `9eceb082d3f1948116c6342475d0daffa9548f6d62bebf2da1c365bfbed38663` |
| `slf4j-api-1.7.36.jar` | `~/.m2/repository` | `d3ef575e3e4979678dc01bf1dcce51021493b4d11fb7f1be8ad982877c16a1c0` |
| `slf4j-simple-1.7.36.jar` | `~/.m2/repository` | `2f39bed943d624dfa8f4102d0571283a10870b6aa36f197a8a506f147010c10f` |
| `org.eclipse.osgi-3.24.300.jar` | `~/.m2/repository` | `4a770aa4a78df653af871073c8b4ddd56884895f5fc71d10c40b4289ac7c8b9f` |
| `org.apache.felix.framework-7.0.5.jar` | `~/.m2/repository` | `aba72932c5ffe52d1ae9fb735415474bc8305fd04f050e851f3a8f67da1834fd` |

Bundles are installed in the order `log4j-api`, the provider bundles of the row, the client. The client bundle is always started. "started" is `Bundle.start()`, "lazy" is `Bundle.start(Bundle.START_ACTIVATION_POLICY)`, "not started" is installed only. The manual on `origin/2.x` `48da08cf3d` has no page or section on installing Log4j in OSGi (`git grep -i osgi` over `src/site/antora/modules/ROOT` finds only plugin ordering, package versioning, header merging and `BundleContextSelector`), so the rows are the reporter's setting, the bundles named in the issue comments (`log4j-core`, `log4j-to-slf4j`, `log4j-to-jul`), the bundle start modes, and the `log4j.provider` property of `manual/installation.adoc` § Installing Simple Logger.

Each cell is five runs. "hangs" is `RESULT not-returned after 8 s` with `main` in `WAITING` inside `ProviderUtil.lazyInit`. "returns" names the logger class the client got. The four columns gave the same result on 2.23.1 and on 2.26.1 in every row, so each column holds both versions.

| Setting (`reach.sh` name) | Equinox 3.24.300, `startlevel` | Felix 7.0.5, `startlevel` | Felix 7.0.5, `direct` | Equinox 3.24.300, `direct` |
|---|---|---|---|---|
| `log4j-api` started, no provider bundle, call from `main` (`api-started-main`, the reporter's setting) | hangs 5 of 5 | hangs 5 of 5 | hangs 5 of 5 | returns 5 of 5, `SimpleLogger` |
| same, with `-Dlog4j.provider=org.apache.logging.log4j.simple.internal.SimpleProvider` (`api-started-main-simpleprovider`) | hangs 5 of 5 | hangs 5 of 5 | hangs 5 of 5 | returns 5 of 5, `SimpleLogger` |
| `log4j-api` started, no provider bundle, call from the client's `BundleActivator` (`api-started-activator`) | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` |
| `log4j-api` lazy, no provider bundle, call from `main` (`api-lazy-main`) | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` |
| `log4j-api` not started, no provider bundle, call from `main` (`api-notstarted-main`) | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` | returns 5 of 5, `SimpleLogger` |
| `log4j-api` and `log4j-core` started (`core-started-main`) | returns 5 of 5, `core.Logger` | returns 5 of 5, `core.Logger` | returns 5 of 5, `core.Logger` | returns 5 of 5, `core.Logger` |
| `log4j-api` started, `log4j-core` lazy (`core-lazy-main`) | hangs 5 of 5 | hangs 5 of 5 | hangs 5 of 5 | returns 5 of 5, `SimpleLogger` |
| `log4j-api` and `log4j-to-slf4j` started, with `slf4j-api` and `slf4j-simple` 1.7.36 (`toslf4j-started-main`) | returns 5 of 5, `SLF4JLogger` | returns 5 of 5, `SLF4JLogger` | returns 5 of 5, `SLF4JLogger` | returns 5 of 5, `SLF4JLogger` |
| `log4j-api` started, `log4j-to-slf4j` lazy (`toslf4j-lazy-main`) | hangs 5 of 5 | hangs 5 of 5 | hangs 5 of 5 | returns 5 of 5, `SimpleLogger` |
| `log4j-api` and `log4j-to-jul` started (`tojul-started-main`) | returns 5 of 5, `JULLogger` | returns 5 of 5, `JULLogger` | returns 5 of 5, `JULLogger` | returns 5 of 5, `JULLogger` |
| `log4j-api` started, `log4j-to-jul` lazy (`tojul-lazy-main`) | hangs 5 of 5 | hangs 5 of 5 | hangs 5 of 5 | returns 5 of 5, `SimpleLogger` |

One run of `api-started-main` on Equinox `startlevel` with a 120 s timeout, per version (`output/reach-<version>/equinox-startlevel-api-started-main-120s`): `RESULT not-returned after 120 s` on 2.26.1 and on 2.23.1.

What the runs print about the lock:

- A hanging run: `LOCK-OWNER after framework start [Start Level: Equinox Container: …]` (or `[FelixStartLevel]`) holds a `ReentrantLock`, and `main` is `WAITING` on that lock with that thread as `lockOwner`
- Equinox `direct`: `LOCK-OWNER after framework start [main]`. `Framework.start()` started the bundles on `main`, and the later call on `main` returned
- A row with a started provider bundle: `LOCK-OWNER after framework start none`
- A lazy provider bundle is in state `STARTING` when the call is made

Not run: the reporter's Eclipse 2024-03 installation (not given), Windows, JDK 21, Apache POI, `main` (3.x), a provider bundle started after the first `LogManager` call, other install orders.

## Workaround on 2.26.1

Start a provider bundle with `Bundle.start()`: `core-started-main`, `toslf4j-started-main` and `tojul-started-main` return 5 of 5 in all four columns. `log4j-to-slf4j` is what the reporter and the second user wrote fixed it for them. Installing the provider bundle is not enough in three of the four columns: with the provider bundle only lazily started the call hangs 5 of 5. The `log4j.provider` property does not avoid the hang.

## Mechanism

Read on `origin/2.x` `48da08cf3d`, `log4j-api`:

1. `org.apache.logging.log4j.util.Activator.start` takes `ProviderUtil.STARTUP_LOCK` and releases it in `unlockIfReady()` only when `ProviderUtil.PROVIDERS` is not empty. It loads providers from bundles that have a bundle context, and again on each `BundleEvent.STARTED`.
2. `ProviderUtil.lazyInit`, called from `LogManager.<clinit>`, takes the same lock with `lockInterruptibly()` and no timeout.
3. The lock is a `ReentrantLock`, so the thread that ran `Activator.start` gets through, and any other thread parks until a provider bundle starts.
