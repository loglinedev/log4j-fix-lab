# Issue #4491 — YAML `yes`/`on` booleans read as `false` when Jackson 3 is present

not reproduced on 2.26.1: Jackson 3 support (#4410, `31eb0e720d`) is in no release; with both jars 2.26.1 parses with Jackson 2, and with Jackson 3 alone it loads no YAML at all
reproduced on 2.x `140ff0af9c` (2.27.0-SNAPSHOT, the base of PR #4514; `origin/2.x` `4a6005db8f` has the same code)
PR #4514 head `1119e84874`: fixed for this configuration in all nine cells (a composite of two YAML files is not, see `../pr-4514/`)

https://github.com/apache/logging-log4j2/issues/4491 · run 2026-12-04, JDK 17.0.14

The first release that will contain Jackson 3 YAML support is 2.27.0. No release contains it today (`git tag --contains 31eb0e720d` is empty).

## Commands

```bash
cd log4j-issue-4491-repro
./run.sh 2.26.1
./run.sh ../../pr-4514/log4j-pr-4514-repro/target/jars-base-140ff0af9c 2.x-base-140ff0af9c
./run.sh ../../pr-4514/log4j-pr-4514-repro/target/jars-head-1119e84874 pr-4514-head-1119e84874
```

- `run.sh <log4j version | jars dir> [label]`; `PAIRS` (default `reporter:2.20.0:3.2.3 old:2.9.0:3.0.0 new:2.23.0:3.3.0`) sets the Jackson 2 and 3 versions.
- `reporter` mode is the issue's own `log4j2.yaml` and steps, unchanged (`src/main/resources/reporter-log4j2.yaml`): write `seed` to `seed.log`, log `m` to `org.example.Service` and `appended` to `app`, shut down. `minimal` mode is one `File` appender with `append: yes`.
- The `reporter` pair declares exactly the two artifacts the issue names, `com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.20.0` and `tools.jackson.dataformat:jackson-dataformat-yaml:3.2.3`. Profile `j2db` adds `jackson-databind` only for Jackson 2 versions below 2.10, which do not bring it.
- The snapshot jars are the ones in `../pr-4514/log4j-pr-4514-repro/target/`; that README says how to rebuild them.

## Results

Expected: `app.log` has two `org.example.Service m` lines, `seed.log` is `[seed, appended]`.

| Cell | 2.26.1 | 2.x `140ff0af9c` | PR head `1119e84874` |
|---|---|---|---|
| Jackson 2.20.0 + 3.2.3 (the issue's classpath) | `YamlConfiguration`, 2 lines, `[seed, appended]` | `Jackson3YamlConfiguration`, 1 line, `[appended]` | `Jackson3YamlConfiguration`, 2 lines, `[seed, appended]` |
| Jackson 2.20.0 only | 2 lines, `[seed, appended]` | 2 lines, `[seed, appended]` | 2 lines, `[seed, appended]` |
| Jackson 3.2.3 only | `XmlConfiguration`, nothing written, `[seed]` | 1 line, `[appended]` | 2 lines, `[seed, appended]` |
| 2.9.0 + 3.0.0 | 2 lines, `[seed, appended]` | 1 line, `[appended]` | 2 lines, `[seed, appended]` |
| 3.0.0 only | nothing written, `[seed]` | 1 line, `[appended]` | 2 lines, `[seed, appended]` |
| 2.23.0 + 3.3.0 | 2 lines, `[seed, appended]` | 1 line, `[appended]` | 2 lines, `[seed, appended]` |
| 3.3.0 only | nothing written, `[seed]` | 1 line, `[appended]` | 2 lines, `[seed, appended]` |
| 2.9.0 only, 2.23.0 only | 2 lines, `[seed, appended]` | 2 lines, `[seed, appended]` | 2 lines, `[seed, appended]` |

The `minimal` rows agree with the `seed.log` column in every cell. Full tables: `output/<label>/matrix.md`.

`output/pr-4514-head-1119e84874-jackson2-declared-first/` is a rerun of the reporter pair with the profiles named in the other order. Maven takes the declaration order from the pom, so the classpath and the result are the same as in the main run; it adds nothing.

One classpath note, not part of the issue: when `jackson-databind` 2.20.0 is declared directly beside Jackson 3.2.3, Maven picks `jackson-annotations` 2.20 and Jackson 3 dies with `NoClassDefFoundError: com/fasterxml/jackson/annotation/JsonSerializeAs` before any configuration is read. Seen in the first run of this folder, at base and at head alike.
