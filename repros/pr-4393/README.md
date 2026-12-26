# PR #4393 — escaping `$`, `:`, `-` and `}` inside `${...}` in StrSubstitutor

https://github.com/apache/logging-log4j2/pull/4393 (issue #2679)

On 2.26.1 there is no way to put a `}` inside a `${...}` expression: the scan for the closing suffix stops at the first `}`, so
`${env:TZ:-%d{HH:mm:ss}{GMT+00}}` leaves `{GMT+00}}` behind as literal text. The PR makes `$` escape `$`, `:`, `-` and `}` inside an
expression (`isEscapeSequence`, `ESCAPABLE_CHARS = ":-}"`). At head `064c183a2e` it also tracks which characters of the expression are
literal text and which came from a nested lookup (`resolveNestedVariables` / `VariableExpression` / `isLiteralEscapeSequence`), and
excludes `$${` from the escape rule. Those are the two regressions the review of `08d297a368` found (nested values unescaped,
`${x:-$${ctx:k}}` giving `set}`), so the run checks both.

The repro loads one XML config whose `PatternLayout` is `${sys:undefined.tz:-%d{HH:mm:ss$}{GMT+00$}} %m%n` and logs `msg`. It also
calls the configuration's own `StrSubstitutor.replace(...)` with `-Dx=set -Dp='a$$b' -Dq='a$}b'` (set in `Repro.java`).

## Commands

```bash
log4j-pr-4393-repro/run.sh 2.26.1 2.26.1
log4j-pr-4393-repro/run.sh /tmp/work/wt/jars-pr-4393 pr-head-064c183a2e
```

## Results

| Version | Case | Expected | Observed | Verdict |
|---|---|---|---|---|
| 2.26.1 | layout `${sys:undefined.tz:-%d{HH:mm:ss$}{GMT+00$}} %m%n` | `HH:mm:ss msg` | `18:36:38${AD11T+00$} msg` | FAIL |
| 2.26.1 | `${sys:undefined:-a$:-b}` | `a:-b` | `a$:-b` | FAIL |
| 2.26.1 | `${sys:undefined:-a$$b}` | `a$b` | `a$$b` | FAIL |
| 2.26.1 | `${sys:x:-$${ctx:k}}`, x set (control) | `set` | `set` | PASS |
| 2.26.1 | `${sys:undefined:-$${ctx:k}}` (control) | `${ctx:k}` | `${ctx:k}` | PASS |
| 2.26.1 | `${sys:undefined:-${sys:p}}`, p=`a$$b` (control) | `a$$b` | `a$$b` | PASS |
| 2.26.1 | `${sys:undefined:-${sys:q}}`, q=`a$}b` (control) | `a$}b` | `a$}b` | PASS |
| 2.26.1 | `${sys:undefined:-plain}` (control) | `plain` | `plain` | PASS |
| PR head `064c183a2e` | layout with `$}` | `HH:mm:ss msg` | `13:06:51 msg` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-a$:-b}` | `a:-b` | `a:-b` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-a$$b}` | `a$b` | `a$b` | PASS |
| PR head `064c183a2e` | `${sys:x:-$${ctx:k}}`, x set | `set` | `set` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-$${ctx:k}}` | `${ctx:k}` | `${ctx:k}` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-${sys:p}}`, p=`a$$b` | `a$$b` | `a$$b` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-${sys:q}}`, q=`a$}b` | `a$}b` | `a$}b` | PASS |
| PR head `064c183a2e` | `${sys:undefined:-plain}` | `plain` | `plain` | PASS |

The two timestamps differ in zone because the 2.26.1 run fell back to local time; the stray `${AD11T+00$}` is the leftover
`{GMT+00$}}` after `%d` parsed `GMT` as a date pattern.

Raw: `output/<label>/result.txt`, `output/<label>/app.log`.

Notes: both regressions from the 2026-10-21 review (`set}` for `${x:-$${ctx:k}}`, and `a$b`/`a}b` for nested lookup values) are gone
at `064c183a2e`. The design change the PR body accepts is still visible: `${sys:undefined:-a$}` gives `a$` on 2.26.1 and stays
unexpanded (`${sys:undefined:-a$}`) on the PR head. `fixed` vs `changed` in the changelog remains a maintainer call.

## Pass of 2026-12-03 — head `ab559c4258` (unchanged since 2026-11-19)

The repro grew in this pass: a rolling appender with the #4001 `filePattern`, the two workarounds from #2666 as controls
(`<Property name="tzPattern">`, `<Property name="CBRACE" value="}"/>`), a thread-context probe written to `sec.log`, and an
allocation count per `replace` call (`ThreadMXBean.getThreadAllocatedBytes`, 200 000 calls after 200 000 warm-up calls).
`run.sh` now caps the captured status output at 200 000 bytes. Written by hand in the existing layout; `oss run --pack` was not
used because the folder already existed from the 2026-10-21 pass.

```bash
~/apache/log4j-wt/mvn1 log4j-pr-4393-repro/run.sh 2.26.1 2.26.1
~/apache/log4j-wt/mvn1 log4j-pr-4393-repro/run.sh <dir with log4j-api and log4j-core 2.27.0-SNAPSHOT built from ab559c4258> pr-head-ab559c4258
```

Both jars of the head run come from the same build of the PR worktree (`log4j-api` and `log4j-core` 2.27.0-SNAPSHOT, paired).

| Case | Expected | 2.26.1 | PR head `ab559c4258` |
|---|---|---|---|
| layout `${sys:undefined.tz:-%d{HH:mm:ss$}{GMT+00$}} %m%n` | `HH:mm:ss msg` | `22:52:41${AD12T+00$} msg` FAIL | `17:22:44 msg` PASS |
| rolling `filePattern="${sys:undefined.pattern:-${sys:outdir}/roll.%d{yyyy-MM-dd$}.%i.log.gz}"`, 40 lines, 200-byte size policy | `roll.<date>.<i>.log.gz` files | 0 files, `ERROR An exception occurred processing Appender rolling`, stray `roll.2026-12-03$.%i.lo61377.61377IST` FAIL | 4 files `roll.2026-12-03.1…4.log.gz` PASS |
| `${sys:undefined:-${sys:LOG_FILE}.%d{yyyy-MM-dd$}.%i.gz}` (#4001) | `myapp.log.%d{yyyy-MM-dd}.%i.gz` | `myapp.log.%d{yyyy-MM-dd$.%i.gz}` FAIL | PASS |
| `${sys:undefined:-a$:-b}` | `a:-b` | `a$:-b` FAIL | PASS |
| `${sys:undefined:-a$$b}` | `a$b` | `a$$b` FAIL | PASS |
| `${sys$:-foo:-d}` | `d` | `foo:-d` FAIL | PASS |
| `${sys:x} ${abc`, x set (unclosed `${` after a variable) | `set ${abc` | PASS | PASS |
| `${sys:x:-$${ctx:k}}`, `${sys:undefined:-$${ctx:k}}`, nested values `a$$b` / `a$}b`, plain default (controls) | unchanged | PASS | PASS |
| workaround `${sys:undefined:-${tzPattern}}` | `%d{HH:mm:ss}{GMT+00}` | PASS | PASS |
| workaround `${sys:undefined:-%d{HH:mm:ss${CBRACE}{GMT+00${CBRACE}}` | `%d{HH:mm:ss}{GMT+00}` | PASS | PASS |
| `sec.log`: 8 thread-context values that look like lookups or escapes, through `$${ctx:c}`, `$${ctx:missing:-d}`, `%X{c}`, `%m` | same bytes on both | — | identical (`diff` empty) |
| `${sys:undefined:-a$}`, `${sys:undefined:-^foo$}` (default ending in `$`) | design change | `a$`, `^foo$` | left unexpanded |

Allocation per `replace` call (bytes, one JVM each; the head was run twice):

| Input | 2.26.1 | PR head |
|---|---|---|
| `${sys:x}` | 563 | 640, 640 |
| `${sys:undefined:-plain}` | 864 | 1064, 1088 |
| text with no variable | 168 | 168 |

Mechanism: every resolved expression now builds a `VariableExpression` (a `BitSet` of literal positions, a second `char[]`) and
runs `unescape` over the name and the default, which is about 80 bytes more for a plain lookup and about 200 more with a default.
Text with no `${` takes the old path.

Raw: `output/2.26.1/`, `output/pr-head-ab559c4258/` (`result.txt`, `app.log`, `sec.log`, the rolled files).
