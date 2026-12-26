# Finding: start-up time and jlink images, Log4j 3.x against 2.x

Status: not filed upstream. Measured 2026-12-02. Related upstream: #3228 (`org.jspecify` module not found), #2383 (XML configuration and `java.xml`), LOG4J2-2438 (jlink, open since 2018), #2111.

## What it checks

- `Hello`: time from JVM start until one line is logged to the console and Log4j is shut down; 15 runs.
- jlink of `org.apache.logging.log4j.core` and `org.apache.logging.log4j.layout.template.json` from the Maven dependency set, then `HelloBase` run inside each image:
  - `plain`: the two modules only
  - `xml`: plus `java.xml`
  - `xml-stripped`: plus `java.xml`, linked with `--strip-debug`

## Commands

```bash
cd log4j-finding-3x-startup-jlink-repro
./run.sh 2.26.1
./run.sh 3.0.0-SNAPSHOT
```

Output: `output/<version>/result.txt`, `startup-ms.txt`, and the jlink and run logs. `target/` holds the images (about 250 MB); delete it after a run.

## Results (JDK 17.0.14, macOS arm64, 2026-12-02)

| Check | 2.26.1 | 3.0.0-SNAPSHOT |
|---|---|---|
| Start-up, median of 15 (min–max) | 177 ms (169–252) | 256 ms (251–277) |
| Classes loaded | 2,235 | 2,613 |
| jlink from the Maven dependency set | works | **fails**: `Module org.jspecify not found, required by org.apache.logging.log4j.layout.template.json` |
| Image size, `plain` | 98 MB | 48 MB (after adding `jspecify` by hand) |
| JDK modules in `plain` | 9, with `java.desktop`, `java.rmi`, `java.scripting`, `java.xml` | `java.base` only |
| `plain` image, XML configuration | logs | **`NoClassDefFoundError: org/xml/sax/SAXException`** |
| `plain` image, JSON configuration | not run (needs Jackson on 2.x) | logs |
| `xml` image, XML configuration | logs | logs |
| `xml-stripped` image, XML configuration | logs | **no log line and no error**; with `-Dlog4j2.debug=true` the status logger says "No Log4j 2 configuration file found" |

The cause of the `--strip-debug` failure has not been traced.
