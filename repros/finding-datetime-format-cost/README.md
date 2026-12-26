# Finding: cost of date and time formatting, Log4j 2.24.3 against 2.26.1

Status: not filed upstream. Checked 2026-12-24.

## What it checks

One thread logs 2,000,000 events through a `File` appender on `/dev/null` (`immediateFlush="false"`), after 200,000 warm-up events. Allocated bytes are read with `ThreadMXBean.getThreadAllocatedBytes`. Seven JVM forks per pattern; the table gives the lowest and the highest fork.

## Commands

```bash
cd log4j-finding-datetime-format-cost-repro
./run.sh 2.24.3
./run.sh 2.26.1
```

## Results (JDK 17.0.14, macOS arm64, 2026-12-24)

| Pattern | 2.24.3, B/event | 2.26.1, B/event | 2.24.3, ns/event | 2.26.1, ns/event |
|---|---|---|---|---|
| `%m%n` | 0–24 | 0–24 | 122–236 | 101–253 |
| `%d` | 0–24 | 0–26 | 117–250 | 127–245 |
| `%d{ISO8601}` | 0–24 | 0–25 | 127–251 | 138–363 |
| `%d{yyyy-MM-dd HH:mm:ss.SSS}` | 0–24 | 0–1 | 138–265 | 121–218 |
| `%d{yyyy-MM-dd HH:mm:ss.SSSSSS}` | 504–528 | 0–24 | 308–350 | 150–293 |
| `%d{yyyy-MM-dd'T'HH:mm:ss.SSSXXX}` | 504–528 | 0–24 | 319–410 | 130–180 |
| `%d{EEE, dd MMM yyyy HH:mm:ss}` | 504–528 | 0–24 | 302–402 | 125–269 |

2.25.0 changelog: "Switch to using Java's `DateTimeFormatter` for date & time formatting of log event instants".

## Not measured

More than one thread, JSON Template Layout timestamps, Log4j 3.
