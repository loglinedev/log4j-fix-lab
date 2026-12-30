# Contributing

This repository holds runnable reproductions of Apache Log4j issues and fixes.
A contribution is one of three things:

- a new case in an existing repro
- a new repro for an upstream issue or pull request
- a correction to a recorded result

## The rules

1. Every change comes through a pull request to `main`. Nobody pushes to `main`
   directly.
2. The maintainer reviews and approves every pull request before it is merged.
3. Nothing here posts, comments or pushes to an Apache project. A finding about
   Log4j is filed upstream by hand, by a person.
4. Recorded output must not contain a home path or a host name.
5. An undisclosed vulnerability in Log4j does not belong here, not as an issue
   and not as a pull request. Report it to Apache Logging Services:
   <https://logging.apache.org/security.html>

## What you need

- A JDK and Maven. The recorded outputs were made with Java 17.
- Git. The commands below also use the GitHub CLI, `gh`.

## Step by step

### 1. Fork and make a branch

```bash
gh repo fork loglinedev/log4j-fix-lab --clone
cd log4j-fix-lab
git switch -c reload-case-pr-4072
```

Name the branch after what it adds.

### 2. Make the change

Most repros have this layout. `repros/pr-4072` is a small one to copy from.

```
repros/pr-4072/
  README.md                        what it checks, the commands, the results table
  log4j-pr-4072-repro/
    pom.xml
    run.sh                         builds and runs the cases on one Log4j version
    src/main/java/Repro.java       the cases
    src/main/resources/log4j2.xml  the configuration under test
  output/<label>/                  what each run printed
```

A case follows these points:

- It prints one line that starts with `PASS` or `FAIL` and carries the value it
  saw, for example
  `FAIL directory not writable at startup: appender created=false`.
- It judges from what was written, such as the content of the log file. The
  exit code proves nothing: Log4j catches an appender error, reports it through
  the status logger, and the JVM still exits with 0.
- Files it writes go under a `logs/` folder. Git ignores `logs/`.

### 3. Run it

```bash
cd repros/pr-4072/log4j-pr-4072-repro
./run.sh 2.26.0
./run.sh 2.26.1
```

`run.sh` takes a released Log4j version, which Maven resolves from Maven
Central. It also takes a folder of `log4j-*.jar` files built from a branch,
followed by a label for the output folder:

```bash
./run.sh /path/to/folder-with-log4j-jars 2.x-HEAD
```

Each run replaces `output/<label>/`.

### 4. Remove your home path from the output

A run writes absolute paths into the output files. Replace your home path with
`$HOME` before you commit:

```bash
cd ../../..
grep -rl "$HOME" repros/pr-4072/output | xargs perl -pi -e 's#\Q$ENV{HOME}\E#\$HOME#g'
grep -r "$HOME" repros/pr-4072/output
```

The last command must print nothing.

### 5. Update the README of the repro

Add your case and its result for each version to the results table in the
repro's own `README.md`.

### 6. Open the pull request

```bash
git add repros/pr-4072
git commit -m "Add a reload case to the #4072 repro"
git push -u origin reload-case-pr-4072
gh pr create --base main
```

In the description, state which versions you ran and paste the `PASS` and
`FAIL` lines they printed.

## What CI does

The `bench` workflow runs on every pull request to `main`. It runs the sample
applications under `apps/` against the configurations under `configs/`.

It does not run anything under `repros/`. That is why the pull request
description has to show what your run printed.

A pull request that changes only `.md` files starts no run.

## Licence

Apache 2.0, see [LICENSE](LICENSE). By opening a pull request you agree that
your contribution is licensed under the same terms.
