# apache/logging-log4j-jakarta issue #64 — Document Log4jShutdownOnContextDestroyedListener for isLog4jAutoShutdownDisabled

reproduced on 2.26.1 and 3.0.0-alpha1
real issue: yes, documentation gap: the behaviour is intended, the page does not describe it

- Issue: https://github.com/apache/logging-log4j-jakarta/issues/64 (open, filed 2026-12-05)
- Drafted in: the maintainer's private review notes (Follow-up 2)
- Repro written 2026-12-05, after the issue was filed

## Command

```bash
cd log4j-jakarta-issue-64-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh 3.0.0-alpha1
```

`Repro.java` builds a `ServletContext` proxy, runs `Log4jServletContainerInitializer.onStartup`, then calls both listeners, once with `isLog4jAutoShutdownDisabled=true` and once without the parameter.

## Results

| Step | 2.26.1, parameter `true` | 3.0.0-alpha1, parameter `true` | both, parameter not set |
|---|---|---|---|
| A. listeners the initializer registers | none | none | `Log4jServletContextListener` |
| B. `Log4jServletContextListener.contextInitialized` | `IllegalStateException` | `IllegalStateException` | no exception |
| C. `Log4jShutdownOnContextDestroyedListener` init and destroy | no exception | no exception | no exception |

Message in B: `Do not use Log4jServletContextListener when isLog4jAutoShutdownDisabled is true. Please use Log4jShutdownOnContextDestroyedListener instead of Log4jServletContextListener.`

Output: `output/2.26.1/result.txt`, `output/3.0.0-alpha1/result.txt`.

## What the page says

`src/site/antora/modules/ROOT/pages/log4j-jakarta-web.adoc:68` in `apache/logging-log4j-jakarta` only says "If set to `true` disables the shutdown of the logger context." It names neither A, B nor the listener in C.

## Not run

No servlet container; the `ServletContext` is a proxy. `main` of `apache/logging-log4j-jakarta` was read through the GitHub API, not built: `Log4jServletContextListener.java:73-77` and `Log4jServletContainerInitializer.java:60-64` carry the checks that the 3.0.0-alpha1 run shows.
