# Issue #4533 — Mark `log4j-spring-boot` as Spring Boot 2 only in the docs

**current behaviour confirmed on 2.26.1** (Spring Boot 2.7.18 on Java 8 and 17; 3.5.16, 4.0.0, 4.0.3, 4.0.4, 4.0.10, 4.1.3 and 4.2.0 on Java 17)
**real issue: yes — class `docs-gap`** (`src/site/antora/modules/ROOT/pages/log4j-spring-boot.adoc`, `pages/manual/systemproperties.adoc`, `partials/manual/systemproperties/properties-log4j-spring-boot.adoc`)
**One sentence of the issue is wider than the runs:** "With Spring Boot 4, keeping the module fails at startup" holds when the module's jar is ahead of `spring-boot` on the class path, which is what Maven produced for 4.2.0 in both declaration orders. With the jar behind `spring-boot` the application starts on every 4.x tried and the module is ignored.
**Found on the way, not in the issue:** with `log4j-spring-boot` declared before `spring-boot-starter` in the pom, Maven drops `spring-jcl` and the application fails with `NoClassDefFoundError: org/apache/commons/logging/LogFactory`, on Spring Boot 2.7.18 too (cell D). Same error as #2384 (closed 2024-03).

Run 2026-12-04 · macOS (Darwin 27.0.0, arm64, 8 GB) · Zulu 8, JBR 17.0.14 · no web server, no database, no Docker

https://github.com/apache/logging-log4j2/issues/4533

## Reporter's input

The issue is a documentation request, so there is no bug to reproduce; the runs show what a user sees today. Its one reproduction line, unchanged:

> To reproduce: add `log4j-spring-boot` to a Spring Boot 4.x application that uses `spring-boot-starter-log4j2`, then start it.

and the behaviour it states:

> Spring Boot 3 and later provide the `spring` lookup, the `SpringProfile` arbiter and the `Environment` property source themselves. With Spring Boot 4, keeping the module fails at startup: `NoSuchMethodError` on 4.0.0–4.0.3, and `IllegalAccessError` from 4.0.4 (spring-projects/spring-boot#49703).

Written by hand in the standard layout. `oss run --pack ~/apache/log4j-fix-lab repro 4533` stops with
`scenario source not found: …/ExceptionScenario.java`. The application is taken from the earlier
`repros/finding-boot49703-log4j-spring-boot/` (2026-11-26), made Java 8 source, with the composite cells, the
Maven-order cells and the newest Spring Boot of each line added.

## The application

`log4j-issue-4533-repro/src/main/java/repro/App.java`: a `@SpringBootApplication` `main` that starts the context, logs
one line on logger `repro` and one on logger `extra`, prints what is in use, closes the context and exits. No web
starter. It prints, each on a `RESULT` line:

- the `LoggingSystem` Spring Boot picked,
- the application's own log line, written through a pattern holding `${spring:spring.application.name}` and an appender chosen by `<SpringProfile name="dev">` (`src/configs/cp/log4j2-spring.xml`),
- the class behind the `spring` lookup and the `SpringProfile` arbiter, and what `${spring:spring.application.name}` resolves to,
- `PropertiesUtil.getProperties().getStringProperty("log4j2.reproProbe")`, a Log4j property set only in `application.properties` (the property source),
- the configuration class and its appenders (`CompositeConfiguration` when `src/configs/override.xml` was merged in).

When startup fails it prints the exception chain and the first four frames of the root cause.

## Command

```bash
cd ~/apache/log4j-fix-lab/repros/issue-4533/log4j-issue-4533-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
```

`run.sh <log4j version>` resolves one class path per Spring Boot version with `mvn dependency:build-classpath`
(`log4j-bom` imported ahead of `spring-boot-dependencies`, so every Log4j jar is the version given), compiles
`App.java` with the JDK of the cell, and starts each cell with a 60 second cap and `-Xmx256m`. Newest of each
line on Central on 2026-12-04 (`maven-metadata.xml` of `org.springframework.boot:spring-boot`): 2.7.18, 3.5.16,
4.0.10, 4.1.3, 4.2.0. `BOOTS` and `EXTRA_BOOTS` change the list.

Modes: `without` (no `log4j-spring-boot` jar), `module-first` (its jar ahead of everything else), `module-last`
(its jar at the end). Cells:

| Cell | What it runs |
|---|---|
| A | `log4j2-spring.xml` on the class path, no profile |
| B | the same with `--spring.profiles.active=dev` |
| C1 | `--logging.config=<base>?override=<override>`: the module's `?override=` composite form, given as a Spring property |
| C2 | `--log4j.configurationFile=<base>?override=<override>` as a Spring property, no `logging.config` |
| C3 | `--logging.config=<base> --logging.log4j2.config.override=<override>`: Spring Boot's own composite property |
| S | `-Dlog4j2.disableCloudConfigLoggingSystem=true`, profile `dev` |
| M | Maven's own class path order, module declared after the starters |
| D | Maven's own class path, module declared before `spring-boot-starter` (`pom-module-declared-first.xml`) |

Output: `output/2.26.1/boot-<version>-java<n>.txt` (19 cells each) and `output/2.26.1/extra-boot-<version>-java17.txt` (2 cells each).

No run on the `2.x` head: `git log rel/2.26.1..origin/2.x -- log4j-spring-boot` is empty, the module's code is the released code.

## Results, log4j 2.26.1

Cells A and B (lookup, arbiter, property source):

| Spring Boot | Java | without the module | module first | module last |
|---|---|---|---|---|
| 2.7.18 | 8, 17 | starts; `SpringProfile` → `CLASS_NOT_FOUND`, lookup `none`, `${spring:…}` left unresolved, `log4j2.reproProbe` → `null`, no application log line | starts; `Log4j2SpringBootLoggingSystem`, `SpringLookup`, `SpringProfileArbiter`, `log4j2.reproProbe` → `fromSpring`; log line `app=repro-app profile=dev probe` | same as module first |
| 3.5.16 | 17 | starts; Spring Boot's `Log4J2LoggingSystem`, `SpringEnvironmentLookup`, `SpringProfileArbiter`, property → `fromSpring`; log line written | starts; the module's three classes are used and work | starts; Spring Boot's classes are used, the module is ignored without a message |
| 4.2.0 | 17 | starts; Spring Boot's classes work | **fails**: `IllegalAccessError: class …Log4j2SpringBootLoggingSystem tried to access method 'void …Log4J2LoggingSystem.<init>(java.lang.ClassLoader)'`, thrown at `Log4j2SpringBootLoggingSystem.<init>(Log4j2SpringBootLoggingSystem.java:77)` | starts; Spring Boot's classes are used, the module is ignored without a message |

Java 8 and Java 17 give the same lines on 2.7.18 (`diff` of the two files shows only JDK stack frames).

Other 4.x versions, cell A:

| Spring Boot | module first | module last |
|---|---|---|
| 4.0.0 | `NoSuchMethodError: …Log4J2LoggingSystem: method 'void <init>(java.lang.ClassLoader)' not found` | starts, Spring Boot's `Log4J2LoggingSystem` |
| 4.0.3 | `NoSuchMethodError`, same message | starts |
| 4.0.4 | `IllegalAccessError` | starts |
| 4.0.10 | `IllegalAccessError` | starts |
| 4.1.3 | `IllegalAccessError` | starts |

Which order does Maven give? Cells M and D:

| Spring Boot | M: module declared after the starters | D: module declared before `spring-boot-starter` |
|---|---|---|
| 2.7.18 | `spring-boot` at 2, module at 18; starts, the module works | `spring-jcl-5.3.31.jar` left out; **fails** `NoClassDefFoundError: org/apache/commons/logging/LogFactory` |
| 3.5.16 | `spring-boot` at 2, module at 19; starts, Spring Boot's classes, module ignored | `spring-jcl-6.2.19.jar` left out; **fails**, same error |
| 4.2.0 | module at 10, `spring-boot` at 12; **fails** `IllegalAccessError` | no jar left out; **fails** `IllegalAccessError` |

Composite configuration, profile `dev`:

| Spring Boot | mode | C1 `logging.config=…?override=…` | C2 `log4j.configurationFile` as a Spring property | C3 `logging.log4j2.config.override` |
|---|---|---|---|---|
| 2.7.18 | without | `XmlConfiguration`, override not merged | Spring Boot's default `[Console]`, property not used | `CompositeConfiguration`; `${spring:…}` unresolved |
| 2.7.18 | module first or last | `CompositeConfiguration [Dev, Extra, Plain]`, `composite line: app=repro-app composite-probe` | Spring Boot's default `[Console]`, property not used | `CompositeConfiguration`, both lines written |
| 3.5.16 | without, module last | `XmlConfiguration [Dev, Plain]`, override **not** merged | default `[Console]` | `CompositeConfiguration`, both lines written |
| 3.5.16 | module first | `CompositeConfiguration`, both lines written | default `[Console]` | `CompositeConfiguration`, both lines written |
| 4.2.0 | without, module last | `CompositeConfiguration`, both lines written | default `[Console]` | `CompositeConfiguration`, both lines written |
| 4.2.0 | module first | `IllegalAccessError` | `IllegalAccessError` | `IllegalAccessError` |

The switch, cell S (`-Dlog4j2.disableCloudConfigLoggingSystem=true`, profile `dev`):

| Spring Boot | module first | module last |
|---|---|---|
| 2.7.18 | starts with Spring Boot's `Log4J2LoggingSystem`; the module's `SpringLookup` and `SpringProfileArbiter` are still in use, `${spring:…}` unresolved, **no application log line** | same as module first |
| 3.5.16 | same: Spring Boot's logging system, the module's lookup and arbiter, `${spring:…}` unresolved, **no application log line** | Spring Boot's classes, log line written |
| 4.2.0 | starts (no `IllegalAccessError`), the module's lookup and arbiter, `${spring:…}` unresolved, **no application log line** | Spring Boot's classes, log line written |

## Mechanism

- `Log4j2SpringBootLoggingSystem(ClassLoader)` calls `super(loader)` on Spring Boot's `Log4J2LoggingSystem`. That constructor is public in 2.7.18 and 3.5.16, absent in 4.0.0–4.0.3 and package-private from 4.0.4, which is the `NoSuchMethodError` and the `IllegalAccessError`.
- `Log4j2SpringBootLoggingSystem.Factory` and Spring Boot's own factory are both `@Order(0)`; the one whose jar is first on the class path is asked first. The `spring` lookup and the `SpringProfile` arbiter have the same plugin names in both jars and follow the same order.
- The module's `SpringLookup` and `SpringProfileArbiter` read the `Environment` only `Log4j2SpringBootLoggingSystem.initialize` stores; with the switch they have none, on Spring Boot 2 as well.
- The published `log4j-spring-boot` pom inherits `spring-core` with `spring-jcl` excluded (`log4j-parent/pom.xml`, the `spring-core` entry of `dependencyManagement`). Declared first, its `spring-core` node wins Maven's mediation and `spring-jcl` is gone for the whole build.

## What the docs can say, each line backed by a cell

1. `log4j-spring-boot` is for Spring Boot 2 (2.7.18, cells A and B).
2. Spring Boot 3 and later have the `spring` lookup, the `SpringProfile` arbiter and the Spring `Environment` as a source of Log4j properties themselves (3.5.16 and 4.2.0, `without`, cells A and B).
3. On Spring Boot 4 the module can stop the application from starting (4.0.0 to 4.2.0, `module first`; 4.2.0 cells M and D). "Can", not "does": `module last` starts.
4. `log4j2.disableCloudConfigLoggingSystem` is not a way round it: the application starts and its log events are lost (cell S, `module first`, all three lines; on 2.7.18 in both orders).
5. One thing is not the same after removing the module on Spring Boot 3: the `?override=` form of `logging.config` (C1 on 3.5.16). `logging.log4j2.config.override` does that job (C3).
