# PR #4468 — Add transitive compileOnlyApi dependencies

Issue #3600 · port of #3450 (`2.x`) to `main` · head `a85ae9d916` · 2026-12-03

## Command

```bash
# in the PR worktree, once per build to compare
./mvnw -pl log4j-core -am clean package -DskipTests -Dspotless.check.skip=true -Dmaven.javadoc.skip=true -Dcyclonedx.skip=true
python3 -I log4j-pr-4468-repro/stage.py <worktree> <label>     # copies jars, flattened POMs, module files
log4j-pr-4468-repro/run.sh main-base pr-4468-head pr-4510-head # javac matrix, then the Gradle consumer
log4j-pr-4468-repro/oneoff.sh main-base pr-4468-head           # JDK 22, and a consumer with no SpotBugs-annotated class
```

Written by hand, not with `oss run --pack`: the check is a compile of a consumer, not a
running app, and three builds are compared side by side (`origin/main` `log4j-parent/pom.xml`,
#4468 head, #4510 head). There is no `pom.xml`: the consumer is a Gradle project
(`build.gradle`, Gradle 9.7.1 from Homebrew, already on the machine; nothing downloaded but
the annotation jars Gradle resolves from Maven Central into `~/.gradle`). Nothing is installed
into `~/.m2`: the jars, the flattened POMs and the `.module` files are copied from each
worktree's `target/` into a file-based repository under `log4j-pr-4468-repro/target/repo/<label>`.

Consumer: `Consumer.java` names `LoggerContext`, `LogEvent`, `FileManager`, `NetUtils` (core)
and `Key` (plugins), compiled with `-Xlint:all -Werror` on JDK 17.0.14.

## Results

Gradle consumer (`output/gradle-<label>.txt`), `implementation 'org.apache.logging.log4j:log4j-core:3.0.0-SNAPSHOT'`:

| Build | Annotation jars on `compileClasspath` | `compileJava` with `-Xlint:all -Werror` |
|---|---|---|
| `origin/main` parent POM (no `.module`) | bnd 7.1.0, error_prone 2.38.0, jspecify 1.0.0, osgi bundle 2.0.0, osgi versioning 1.1.2 (all through `log4j-api:2.26.1`'s own module file) | FAILED, 6 warnings, `class file for edu.umd.cs.findbugs.annotations.SuppressFBWarnings not found` |
| #4468 head `a85ae9d916` | the same five; bnd 7.4.0 and jspecify 1.0.1 instead | FAILED, the same 6 warnings |
| #4510 head `94c9d5b092` | the five plus spotbugs-annotations 4.10.4 and jsr305 3.0.2 | passes |

`runtimeClasspath` is the four Log4j jars in all three.

javac matrix (`output/javac-<label>.txt`), jars taken from the `apiElements` list of the
`log4j-core` module file, one library removed at a time:

| Variant | #4468 head, class path | #4468 head, module path | #4510 head, both |
|---|---|---|---|
| as published | exit 1, `SuppressFBWarnings` | exit 1, `SuppressFBWarnings` | exit 0 |
| without jspecify | no change | no change | exit 0 |
| without bnd annotation | + `ServiceConsumer` | + `ServiceConsumer` | exit 1 |
| without error_prone | no change | no change | exit 0 |
| without osgi bundle | + `Requirement`, `Requirements` | + the same | exit 1 |
| without osgi versioning | no change | no change | exit 0 |
| without spotbugs | (not in the list) | (not in the list) | exit 1 |
| plus spotbugs-annotations | exit 0 | exit 0 | (in the list) |

`origin/main` build on the module path: exit 1 with `ServiceConsumer` and `SuppressFBWarnings`
missing even when the consumer puts all six jars on the module path. The module descriptor
has no `requires static` for them, so the `bnd-jpms-module-info` half of the change is what
a module-path consumer needs.

`output/oneoff.txt`: javac 22.0.2 gives the same 6 warnings; a consumer that names no
SpotBugs-annotated class (`src/nospotbugs`) compiles clean with the five libraries.

## Mechanism

`main` still declares `com.github.spotbugs:spotbugs-annotations` as `provided` in
`log4j-parent/pom.xml`, and 33 main-code files carry `@SuppressFBWarnings(value = …,
justification = …)` (`CLASS` retention). `2.x` removed that dependency in #3985, so the
current `2.x` lists have five libraries; #3450 as merged had six. javac warns for every
annotation element whose annotation class is missing, and `-Werror` turns that into a
failed build. #4468 copies the five-library lists; #4510 keeps SpotBugs in both lists.
