# Finding: Log4j and Maven 4

Checked on 2026-12-12 for apache/logging-log4j2#3780 ("Migrate to Maven 4").
Maven 4.0.0-rc-7 against Maven 3.9.16, Java 17, on shallow scratch clones of `2.x` (d0f71b6) and `main` (f8fe2de).

## Results

| Check | Maven 3.9.16 | Maven 4.0.0-rc-7 |
|---|---|---|
| `consumer/`: import `log4j-bom` 2.26.1, depend on `log4j-core`, `dependency:resolve` | passes | passes |
| `2.x`, `-DskipTests package` | 39 modules, 1:33 min | 39 modules, 2:10 min |
| `main`, `-DskipTests package` | not run | 31 modules, 1:29 min |
| `2.x`, `-P release -Drevision=2.27.0 -DskipTests -Dsign.skip=true install` into a scratch local repository | passes, 11:59 min | passes, 9:37 min |
| `2.x`, `verify` with tests | OSGi tests pass (run alone) | 11,720 tests, 0 failures, 7 errors, all in `log4j-osgi-test` |
| `main`, `verify` with tests | not run | 8,469 tests, 0 failures, 5 errors, all in `log4j-osgi-test` |

## Differences between the two builds of `2.x`

- All 39 jars: class files and manifest identical. Two entries differ in each: `META-INF/maven/**/pom.xml` (element order) and `META-INF/DEPENDENCIES` (module URL).
- Module URL under Maven 4: `https://logging.apache.org/log4j/2.x/log4j/log4j-api/` instead of `https://logging.apache.org/log4j/2.x/`.
- Maven 4 installs two POMs per module: `-build.pom` and a consumer `.pom`. For `log4j-api` the consumer POM has 62 lines (Maven 3: 90).
- The consumer POM has no `published-with-gradle-metadata` marker in any of the 31 modules (Maven 3: present; published 2.26.1: present in 28 of 28 fetched), no licence header, no `<url>` and no `<licenses>`.
- The consumer POM still contains the `<build>` section and the `bnd-*` properties.
- CycloneDX SBOM of `log4j-api`: identical.
- OSGi tests on Maven 4: `URL [org.apache.logging.log4j.api.link] could not be resolved from classpath`.

## Published today (2.26.1, Maven Central)

- Each artifact has a signature, a CycloneDX SBOM and Gradle module metadata.
- Of 28 module POMs listed in the BOM: 13 carry a `<build>` section, 174 test-scope dependencies in total.
- No version property is left undefined.

## Not possible here

- Signing and upload to the staging repository (needs the release key and credentials).
- Maven 4.0.0 is not released; rc-7 is from 2026-09-24.

## Run

```
tools/apache-maven-4.0.0-rc-7/bin/mvn -q -B -f consumer/pom.xml dependency:resolve
```

`tools/` is a download of `apache-maven-4.0.0-rc-7-bin.zip` from repo.maven.apache.org and is not meant to be committed.
