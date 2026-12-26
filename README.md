# log4j-fix-lab

Runnable reproductions of Apache Log4j bugs and their fixes. Each folder under
[`repros/`](repros/README.md) takes one upstream issue or pull request, shows
the problem on a released version, and shows the fix on the build that
contains it.

**This is not an Apache Software Foundation project.** It is maintained by
Logline and is not endorsed by or affiliated with the ASF. Apache Log4j is a
trademark of the Apache Software Foundation.

## Try a fix yourself

You need a JDK and Maven. The recorded outputs were made with Java 17.

```bash
git clone https://github.com/loglinedev/log4j-fix-lab && cd log4j-fix-lab
cd repros/pr-4186/log4j-pr-4186-repro
./run.sh 2.26.1 2.26.1
```

`run.sh` takes a released Log4j version, which it resolves from Maven Central,
and a label. It prints one `PASS` or `FAIL` line per case and writes the full
output to `repros/pr-4186/output/<label>/`.

To see a fix that is not released yet, build that Log4j branch, copy its
`log4j-*.jar` files into one folder, and pass the folder in place of the
version:

```bash
./run.sh /path/to/folder-with-log4j-jars 2.x-HEAD
```

Every repro's own `README.md` states what it checks, the commands, and a
results table. To try your own case, edit `src/main/java/Repro.java` and
`src/main/resources/log4j2.xml` in the repro folder and run it again.
