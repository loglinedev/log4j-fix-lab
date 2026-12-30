# log4j-fix-lab

Runnable reproductions of Apache Log4j bugs and their fixes. Each folder under
[`repros/`](repros/README.md) takes one upstream issue or pull request, shows
the problem on a released version, and shows the fix on the build that
contains it.

**This is not an Apache Software Foundation project.** It is maintained by
Logline and is not endorsed by or affiliated with the ASF. Apache Log4j is a
trademark of the Apache Software Foundation.

## Run a repro

You need a JDK and Maven. The recorded outputs were made with Java 17.

```bash
git clone https://github.com/loglinedev/log4j-fix-lab && cd log4j-fix-lab
cd repros/pr-4186/log4j-pr-4186-repro
./run.sh 2.26.1 2.26.1
```

`run.sh` takes a released Log4j version, which it resolves from Maven Central,
and a label. It prints one `PASS` or `FAIL` line per case and writes the full
output to `repros/pr-4186/output/<label>/`.

Every repro's own `README.md` states what it checks, the commands, and a
results table.

## Try a fix that is not released yet

Build that Log4j branch, copy its `log4j-*.jar` files into one folder, and pass
the folder in place of the version:

```bash
./run.sh /path/to/folder-with-log4j-jars 2.x-HEAD
```

## Try your own case

Edit `src/main/java/Repro.java` and `src/main/resources/log4j2.xml` in the
repro folder and run it again.

## What is in the repository

| Folder | Content |
|---|---|
| [`repros/`](repros/README.md) | One folder per reproduction. `pr-<number>` is an upstream pull request, `issue-<number>` an upstream issue, `finding-<name>` a problem found during a run |
| `apps/` | Sample applications that the CI workflow runs |
| `configs/` | Log4j configuration files, grouped by format |
| `infra/` | Docker Compose file and init scripts for the services some apps need |
| `log4j-samples/` | Candidate modules for the `logging-log4j-samples` repository. They are not part of this project's build |
| `docs/evidence/` | Saved logs from runs |

## Contributing

Changes come through a pull request to `main`, and the maintainer approves each
one. [CONTRIBUTING.md](CONTRIBUTING.md) is the step-by-step guide.

## Licence

Apache 2.0, see [LICENSE](LICENSE).
