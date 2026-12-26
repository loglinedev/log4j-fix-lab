# Finding: a tamper-evident log file (prototype)

Status: prototype, not filed upstream. Measured 2026-12-09. No class in log4j-core does this today.

## What it checks

`probe.ChainedFileAppender` (about 100 lines) writes each line followed by ` #` and the HMAC-SHA256 of the previous line's value and the line. `probe.Main` writes events from 8 threads, then verifies the file four times: untouched, with one line edited, with one line deleted, and with the last 1,000 lines cut off. Configurations: a plain `File` appender, the prototype, and the prototype behind `AsyncAppender`.

## Command

```bash
cd log4j-finding-tamper-evident-log-repro
./run.sh 2.26.1
```

## Results (2.26.1, JDK 21.0.12, macOS arm64 laptop)

| config | runs | B/event | elapsed ms | lines written | untouched file | one line edited | one line deleted | last 1000 lines cut off |
|---|---|---|---|---|---|---|---|---|
| plain | 5 | 21-54 | 212-300 | - | - | - | - | - |
| chained | 5 | 441-481 | 331-429 | all | intact | detected | detected | intact |
| chained-async | 5 | 522-562 | 496-665 | all | intact | detected | detected | intact |

## Reading

- An edited line and a deleted line are both detected, at the right line number, also behind `AsyncAppender`.
- Cutting off the end of the file is not detected: a chain alone cannot show that it once was longer.
- The prototype allocates 441 to 562 B per event against 21 to 54 B for the plain file appender.

## Limits

- The key is in the configuration file. No rotation, no restart (the chain starts from zero), no garbage-free path.
- The first version overrode `stop()` and not `stop(long, TimeUnit)`, so the last buffer was never written and about 157 lines were missing; fixed, and the run now checks the line count.
