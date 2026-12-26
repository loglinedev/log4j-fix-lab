# PR #4396 — Fix `%m{html}` silently dropping the log message (#4344)

**Verdict: the closed head `f329cd84cc` fixes #4344, and so does `origin/2.x` (`4a6005db8f`, through #4371, `79d4a2d5ad`). The two differ in one character class: an apostrophe is `&#39;` on the closed head and `&apos;` on `origin/2.x`.**

https://github.com/apache/logging-log4j2/pull/4396 · closed unmerged 2026-10-15 by its author as a duplicate of #4371 · run 2026-12-04 for the retrospective review

Written by hand in the standard layout: `oss run --pack ~/apache/log4j-fix-lab repro <N>` has no scenario source for this PR.

## Mechanism

`MessagePatternConverter.loadMessageRenderer` maps the option `html` (any case) to `HtmlTextRenderer`. Up to 2.26.1 both `render` methods of that class are empty, so `RenderingPatternConverter.format` formats the message into a working builder and then appends nothing. The closed head appends `Transform.escapeHtmlTags(input)`, the escaper `HtmlLayout` uses. `origin/2.x` appends the text and escapes it in place with `StringBuilders.escapeXml`.

## Commands

```bash
cd log4j-pr-4396-repro
~/apache/log4j-wt/mvn1 ./run.sh 2.26.1
~/apache/log4j-wt/mvn1 ./run.sh head target/head-jars-f329cd84cc pr-4396-head-f329cd84cc
~/apache/log4j-wt/mvn1 ./run.sh head target/jars-2x-4a6005db8f origin-2.x-4a6005db8f
```

Outputs: `output/run-<label>.txt`.

## Jars

- `target/head-jars-f329cd84cc/`: `log4j-api` and `log4j-core` 2.27.0-SNAPSHOT built from the PR head in the worktree `~/apache/log4j-wt/pr4396` with `./mvnw -pl log4j-core-test -am package -Dtest=org.apache.logging.log4j.core.pattern.MessagePatternConverterTest -Dsurefire.failIfNoSpecifiedTests=false -Dspotless.check.skip=true -Dmaven.javadoc.skip=true`, then copied from `log4j-api/target/` and `log4j-core/target/`. Rebuild: `git fetch origin pull/4396/head`, check out `f329cd84cc`, run the same command.
- `target/jars-2x-4a6005db8f/`: the same two jars built from `origin/2.x` at `4a6005db8f`, copied from `../issue-4262/log4j-issue-4262-repro/target/jars-2x-head-4a6005db8f/` (built 2026-12-04 08:07). Rebuild: check out `4a6005db8f`, `./mvnw -pl log4j-core -am package -DskipTests`.

## Results

| Case | Pattern | 2.26.1 | PR head `f329cd84cc` | `origin/2.x` `4a6005db8f` |
|---|---|---|---|---|
| `logger.info("Hello")` through `log4j2.xml` | `[%p] %m{html}%n` | `[INFO] ` FAIL | `[INFO] Hello` PASS | `[INFO] Hello` PASS |
| markup in parameters | `%m{html}` | empty FAIL | `User &lt;b&gt;Tom &amp; Jerry&lt;/b&gt; said: &quot;it&#39;s&quot;` PASS | `… &quot;it&apos;s&quot;` PASS |
| apostrophe | `%m{html}` | empty | `it&#39;s` | `it&apos;s` |
| U+0001 | `%m{html}` | empty | `a` U+FFFD `b` | `a` U+FFFD `b` |
| lone low surrogate, lone high surrogate | `%m{html}` | empty | U+FFFD | U+FFFD |
| surrogate pair | `%m{html}` | empty | kept | kept |
| text of the pattern around the message | `<td>%m{html}</td>` | `<td></td>` | `<td>&lt;x&gt;</td>` | `<td>&lt;x&gt;</td>` |
| control: no option | `%m` | `<x>` | `<x>` | `<x>` |
| control: unknown option | `%m{nosuchoption}` | `<x>`, no status message | same | same |
| alternative that exists since 2.10 | `%enc{%m}{HTML}` | `it&apos;s &lt;x&gt;` | same | same |
| 160 000 times `<` | `%m{html}` | length 0 | length 640 000, 3 ms | length 640 000, 2 ms |

The cost row doubles the input four times (20 000 to 160 000); the time stays between 1 and 3 ms on both builds, so neither is quadratic. Single run on a laptop, read as "no blow-up", not as a speed comparison.

## What the closed head has that `origin/2.x` does not

Only the apostrophe entity: `&#39;` (the form `HtmlLayout` writes) against `&apos;` (the form `%enc{…}{HTML}` writes). `&apos;` is defined in HTML5 and XHTML, not in HTML 4.
