# PR #4510 — [main] Add transitive `compileOnlyApi` dependencies (#3450 port)

Issue #3600 · port of #3450 (`2.x`) to `main` · head `94c9d5b092` · 2026-12-03

## Command

```bash
# in the PR worktree, once per build to compare
./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dcyclonedx.skip=true
python3 -I log4j-pr-4510-repro/stage.py <worktree> <label>
log4j-pr-4510-repro/run.sh main-base pr-4510-head pr-4510-minus-spotbugs-module-name
```

Written by hand, not with `oss run --pack`: the check is a compile of a consumer, not a
running app, and three builds are compared (`origin/main` `log4j-parent/pom.xml`, the PR
head, the PR head with line 161 `com.github.spotbugs.annotations,` deleted). The scripts are
the ones from `../pr-4468/`. There is no `pom.xml`: the consumer is a Gradle project
(Gradle 9.7.1 from Homebrew, already on the machine). Nothing is installed into `~/.m2`;
jars, flattened POMs and `.module` files are copied from the worktree's `target/` into
`log4j-pr-4510-repro/target/repo/<label>`.

Consumer: `Consumer.java` names `LoggerContext`, `LogEvent`, `FileManager`, `NetUtils` (core)
and `Key` (plugins), compiled with `-Xlint:all -Werror` on JDK 17.0.14.

## Results

| Build | Annotation jars on Gradle `compileClasspath` | Gradle `compileJava` | javac class path | javac module path |
|---|---|---|---|---|
| `origin/main` parent POM | bnd 7.1.0, error_prone 2.38.0, jspecify 1.0.0, osgi bundle 2.0.0, osgi versioning 1.1.2 (through `log4j-api:2.26.1`) | FAILED, 6 `SuppressFBWarnings` warnings | exit 1 (`ServiceConsumer`, `SuppressFBWarnings`) | exit 1, also with all six jars supplied |
| PR head `94c9d5b092` | bnd 7.4.0, error_prone 2.38.0, jspecify 1.0.1, osgi bundle, osgi versioning, spotbugs-annotations 4.10.4, jsr305 3.0.2 | passes | exit 0 | exit 0 |
| PR head minus line 161 | the same as the head | passes | exit 0 | exit 0 |

`runtimeClasspath` is the four Log4j jars in all three.

One library removed at a time at the PR head (`output/javac-pr-4510-head.txt`), same rows on
class path and module path: without bnd annotation exit 1; without osgi bundle exit 1;
without spotbugs-annotations exit 1; without jspecify, error_prone or osgi versioning exit 0.

## Mechanism

`main` declares six `provided` annotation libraries in `log4j-parent/pom.xml`; 33 main-code
files carry `@SuppressFBWarnings(value = …, justification = …)`. javac warns for each
annotation element whose annotation class is missing, and `-Werror` fails the build. The PR
publishes all six as `compileOnlyApi` and names five in `modules=` (jspecify is written by
bnd already). The `com.github.spotbugs.annotations` module name changes the descriptor
(`requires static com.github.spotbugs.annotations`) but not this compile: the other
annotation jars are automatic modules, and one required automatic module makes every
automatic module on the path readable.
