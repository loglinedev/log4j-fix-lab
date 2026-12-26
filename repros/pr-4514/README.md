# PR #4514 — YAML 1.1 boolean words with Jackson 3

https://github.com/apache/logging-log4j2/pull/4514 (fixes #4491, a regression of #4410)

Verdict, 2026-12-04, head `1119e84874`: the PR fixes the single-file case in every Jackson 3 cell. A composite of two YAML files and `String`-typed booleans (`Failover`, `Rewrite` `ignoreExceptions`) still read the old way, and `y`, quoted `"yes"` and lookup results are `true` only under Jackson 3.

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro 4514` stopped with "scenario source not found".

Review: the maintainer's private review notes. Issue repro: `../issue-4491/`.

## Commands

```bash
cd log4j-pr-4514-repro
export JAVA8_HOME=/Library/Java/JavaVirtualMachines/zulu-8.jdk/Contents/Home
./run.sh 2.26.1
./run.sh target/jars-base-140ff0af9c base-140ff0af9c
./run.sh target/jars-head-1119e84874 head-1119e84874
J2SET="2.4.0 2.23.0" ./run.sh target/jars-head-1119e84874 head-1119e84874-j2-2.4.0
./run.sh target/jars-ALTC alt-converter-accepts-aliases
./run.sh target/jars-ALTB alt-normalize-in-jackson3-tree
```

- `run.sh <log4j version | jars dir> [label]`. `J2SET` (default `2.9.0 2.23.0`) and `J3SET` (default `3.0.0 3.3.0`) are the old and new Jackson versions. `JAVA8_HOME` adds the Java 8 cells.
- Cells: `j2-<old>`, `j3-<old>`, `j2-<old>+j3-<old>`, `j2-<new>`, `j3-<new>`, `j2-<new>+j3-<new>`, `no-jackson`, `no-jackson-java8`, `j2-<new>-java8`. One JVM per cell and mode, JDK 17.0.14. Maven resolves each cell's classpath on its own (profiles `j3`, `j2`).
- Modes of `Probe`: `scalars` (every YAML 1.1 and 1.2 boolean spelling, quoted and unquoted, on `additivity`, plus other attribute types and the strings that must stay strings), `reporter` (the configuration from #4491), `composite` (two YAML files), `formats` (XML, JSON, properties).
- Every cell prints the configuration class it loaded, so a fallback cannot pass as a result.
- Output per run: `output/<label>/result.tsv`, `matrix.md`, and one folder per cell with `jars.txt` and the bounded status output.

## Jars

- `target/jars-base-140ff0af9c` and `target/jars-head-1119e84874`: `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT built in a worktree of the PR with `./mvnw -pl log4j-core -am package -DskipTests -Dspotless.check.skip=true` and copied here. The head needs the changelog entry patched first (`<code>` to backticks), or the root module stops at `validate-changelog`. To rebuild: `gh pr checkout 4514`, patch that file, run the command, copy `log4j-api/target/log4j-api-2.27.0-SNAPSHOT.jar` and `log4j-core/target/log4j-core-2.27.0-SNAPSHOT.jar`; for the base do the same at `140ff0af9c`.
- `target/jars-ALTC`: head plus `TypeConverters.BooleanConverter` accepting the words for every format. `target/jars-ALTB`: head plus the normalization moved into `Jackson3YamlConfiguration.processAttributes`. Both are the alternatives of the review, not proposals.
- Release jars come from `~/.m2`. Nothing was installed there; no snapshot was installed.

## Results

Jackson 3 columns (3.0.0 and 3.3.0, alone and beside Jackson 2) against Jackson 2 columns (2.9.0, 2.23.0):

| Case | 2.26.1 | base `140ff0af9c` | head `1119e84874` |
|---|---|---|---|
| configuration loaded, Jackson 3 only | `XmlConfiguration` (no Jackson 3 support) | `Jackson3YamlConfiguration` | `Jackson3YamlConfiguration` |
| configuration loaded, both | `YamlConfiguration` | `Jackson3YamlConfiguration` | `Jackson3YamlConfiguration` |
| reporter config `seed.log`, Jackson 3 | n/a | `[appended]` | `[seed, appended]` |
| `additivity: yes Yes YES on On ON`, Jackson 3 | n/a | `false` | `true` |
| same, Jackson 2 | `true` | `true` | `true` |
| composite `additivity: yes`, Jackson 3 | n/a | `false` | `false` |
| composite `additivity: yes`, Jackson 2 | `true` | `true` | `true` |
| `Failover ignoreExceptions: no`, Jackson 3 | n/a | `true` | `true` |
| `Failover ignoreExceptions: no`, Jackson 2 | `false` | `false` | `false` |
| `y`, `Y`, `yEs`, quoted `"yes"`/`'on'`, `${sys:probe.yes}`, Jackson 3 | n/a | `false` | `true` |
| same, Jackson 2.9.0 and 2.23.0 | `false` | `false` | `false` |
| appender `name: yes`, `Property` value `NO`, Jackson 3 | n/a | `yes`, `NO` | `yes`, `NO` |
| same, Jackson 2 | `true`, `false` | `true`, `false` | `true`, `false` |
| XML `additivity="yes"`, every cell | `false` | `false` | `false` |

- Jackson 2.4.0 reads unquoted `y`, `Y` and `yEs` as `true`; 2.9.0 and 2.23.0 read them as strings.
- `j2-2.4.0+j3-3.0.0` exits with `NoClassDefFoundError: com/fasterxml/jackson/annotation/JsonMerge` at base and at head: Maven mediates `jackson-annotations` to 2.4.0. Not the PR.
- Alternative C: every Jackson cell agrees on all 22 words, quoted or not, and composite works, but XML `additivity="yes"` becomes `true` and `Failover` still differs.
- Alternative B: composite and `Failover` work, but `name: yes` becomes `true` and `Property` `NO` becomes `false` under Jackson 3.

## Mechanism

Jackson 2 resolves `yes`/`on` to a boolean in the parser and Log4j stores `"true"`. Jackson 3 follows YAML 1.2 and hands over the string `yes`; `Boolean.valueOf("yes")` is `false`. The PR maps the words to `true`/`false` in the two attribute visitors and the two `includeLocation` parsers, only for boolean targets and only when the `Configuration` passed in is a `Jackson3YamlConfiguration`. A `CompositeConfiguration` is not one, and an attribute declared as `String` never reaches the mapping.
