# PR #4240 — Port `MessageFactory`-namespaced logger registry from `2.x`

**Verdict: no difference seen: two loggers with one name and different `MessageFactory`s, `getLogger(name, null)`, `hasLogger`, the formatted output and the status listener are identical on 3.0.0-beta3 (Central) and `origin/main` `f8fe2dedd2`.**
State: MERGED into `main`, merge commit `137a2a476ed25aa0231699c8fed1f9bd792feb87` (an ancestor of `origin/main`, checked with `git merge-base --is-ancestor`).
Release: unreleased (no `rel/` tag contains it; the newest 3.x release on Central is 3.0.0-beta3).
Review file: the maintainer's private review notes
PR: https://github.com/apache/logging-log4j2/pull/4240 · run on 2026-12-04, macOS, Java 17.0.14.

The original 2.x change is #2936 (`724281cec4` on `2.x`). `git tag --contains 724281cec4` starts at `rel/2.25.0`, but 2.24.1 already carries it: the `2.24.x` branch took it as #2961 (`2062676c28`), and `rel/2.24.1` has `src/changelog/2.24.1/2936_make_LoggerRegistry_MessageFactory_namespaced.xml` and no `checkMessageFactory` in `LoggerContext`. So the 2.x columns are 2.24.0 (without) and 2.24.1 (with), both from Central.

Written by hand in the standard layout; one source file runs unchanged on 2.x and 3.x.

## Command

```bash
cd log4j-pr-4240-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.24.0
~/apache/log4j-wt/mvn1 ./run.sh 2.24.1
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-beta3
~/apache/log4j-wt/mvn1 ./run.sh ../target/main-jars-f8fe2dedd2 main-head-f8fe2dedd2
```

Also run: 2.24.3 and 2.25.0, same output as 2.24.1 (`output/2.24.3/`, `output/2.25.0/`).

`target/main-jars-f8fe2dedd2/` holds `log4j-core`, `log4j-kit` and `log4j-plugins` 3.0.0-SNAPSHOT built in the worktree at `origin/main` `f8fe2dedd2`
(`./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dcyclonedx.skip=true`, nothing installed);
`run.sh` pairs them with `log4j-api` 2.26.1, the version `main` declares. `pom-3x.xml` resolves a 3.x release.

## What the repro does

`Repro.java` registers a `StatusListener` at `WARN` and logs one self-check warning through it, then asks for:

1. `LogManager.getLogger("com.foo")`
2. `LogManager.getLogger("com.foo", StringFormatterMessageFactory.INSTANCE)`
3. `LogManager.getLogger("com.foo", (MessageFactory) null)`
4. the call of step 2 again
5. and 6. the reverse order on `com.bar`: the `printf` factory first, the plain call second

Each logger then logs `"braces {} percent %s"` with one argument, so the line shows which factory formatted it. The appender pattern is `CFG-4240|%c|%m%n`: a line with that prefix can only come from the repro's own configuration file (passed as `log4j2.configurationFile` and as `log4j.configuration.location`).

## Results

| | 2.24.0 | 2.24.1 | 3.0.0-beta3 | `origin/main` `f8fe2dedd2` |
|---|---|---|---|---|
| 1 `getLogger(name)` | `ReusableMessageFactory` | same | same | same |
| 2 `getLogger(name, printf)` | `StringFormatterMessageFactory`, a different instance from 1 | same | same | same |
| 3 `getLogger(name, null)` | `ReusableMessageFactory`, the instance of 1 | same | same | same |
| 4 `getLogger(name, printf)` again | the instance of 2 | same | same | same |
| 6 plain call after a `printf` one | `ReusableMessageFactory`, a different instance from 5 | same | same | same |
| line from 1 and 3 | `CFG-4240\|com.foo\|braces FROM-1 percent %s` | same | same | same |
| line from 2 | `CFG-4240\|com.foo\|braces {} percent FROM-2` | same | same | same |
| `hasLogger(name)`, `(name, printf)`, `("never", printf)` | `true`, `true`, `false` | same | same | same |
| status entries about the message factory | **1** | 0 | 0 | 0 |
| listener self-check seen | yes | yes | yes | yes |

The 2.24.0 status entry, from step 3:

```
WARN The Logger com.foo was created with the message factory org.apache.logging.log4j.message.ReusableMessageFactory@47d90b9e and is now requested with a null message factory (defaults to org.apache.logging.log4j.message.ParameterizedMessageFactory), which may create log events with unexpected formatting.
```

Full output in `output/<label>/result.txt`.

## Mechanism

- On `main`, `LoggerContext.checkMessageFactory` was the leftover warning of the old name-keyed lookup. #4240 deletes it and its call in `getLogger(String, MessageFactory)`, which now is `loggerRegistry.computeIfAbsent(name, actualMessageFactory, this::newLogger)`.
- 3.0.0-beta3 still has the method (`git show rel/3.0.0-beta3:…/LoggerContext.java`, line 191) and the run prints no warning from it: `getLogger` calls it with the already-resolved factory (never `null`) on a logger it has just looked up by that same factory, so neither branch can be true. So the removal changes nothing a caller can see, and the two 3.x columns are equal.
- The warning is only reachable on 2.24.0, where a `null` request is compared with the constant `ParameterizedMessageFactory` while the logger has the `ReusableMessageFactory` default; 2.24.1 (#2936 through #2961) removes that.

## Where the run differs from the review file

The review's Background says that before #2936 `getLogger("com.foo", StringFormatterMessageFactory.INSTANCE)` after a plain `getLogger("com.foo")` "returned the `{}` logger" and that "whichever call site ran first won". The 2.24.0 run does not show that: step 2 gets its own `StringFormatterMessageFactory` logger and formats `%s`, in both orders. The only thing #2936 removes for this sequence is the status warning on the `null` request.

## Not run

- `LoggerTest` in the worktree (the review ran it; this folder is the user-visible side only).
- Issue #2962 (the port tracker) is not closed by a keyword in the PR, and there is no behaviour to reproduce for it; no `issue-2962` folder.
