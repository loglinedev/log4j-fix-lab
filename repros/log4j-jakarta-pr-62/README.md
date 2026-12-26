# logging-log4j-jakarta#62: cookie NPE and nested request binding in the Web Lookup

Checks whether the two bugs that apache/logging-log4j-jakarta#62 claims to fix exist on `main` of
`apache/logging-log4j-jakarta` (the 3.x home of `log4j-jakarta-web`), and whether the PR removes them.

Written by hand in the workout layout: `oss run --pack` builds `apache/logging-log4j2`, and this code lives in another repository.

## Command

```bash
git clone https://github.com/apache/logging-log4j-jakarta.git <main checkout>
git -C <main checkout> fetch origin pull/62/head
git -C <main checkout> worktree add --detach <pr checkout> FETCH_HEAD

log4j-jakarta-pr-62-repro/run.sh main-5de08ff  <main checkout>
log4j-jakarta-pr-62-repro/run.sh pr-62-27313e8 <pr checkout>
```

`run.sh` compiles `log4j-jakarta-web/src/main/java` of the given checkout together with `WebLookupRepro`, and runs it.
Output goes to `output/<label>/run.log`; the commit of the checkout is in `output/<label>/source-commit.txt`.

## Results, 2026-12-15, JDK 17.0.14

| Case | `main` at `5de08ff` | PR 62 at `27313e8` |
|---|---|---|
| Control: `${web:request.uri}` inside the filter | `/no-cookies` | `/no-cookies` |
| 1. `${web:cookie.foo}` on a request without cookies | `NullPointerException: Cannot read the array length because "array" is null` | `null` |
| 2. `${web:request.uri}` before, inside and after a nested `log4j.requestExecutor` call | `[/outer, /inner, null]` | `[/outer, /inner, /outer]` |

Both bugs exist on `main` and both are gone with the PR.

## Mechanism

1. `HttpServletRequest.getCookies()` returns `null` when the client sent no cookie. `WebLookup` passes that to `Stream.of(...)`.
2. `Log4jServletFilter.doFilter` and the `log4j.requestExecutor` consumer both end with `CURRENT_REQUEST.remove()`.
   A `log4j.requestExecutor` call made on the request thread therefore drops the request the filter had bound.

## Limits of this run

- The module sources are compiled against the released `log4j-core` 3.0.0-beta3, not the 3.0.0 snapshot that `main` declares.
- Annotation processing is off, so the plugin index is not built; `WebLookup.lookup` is called directly, not through `${web:...}` in a configuration.
- The request is Spring's `MockHttpServletRequest` 6.1.14, which returns `null` for no cookies, as the Servlet API specifies. No real container was started.
- Case 2 needs application code that calls `log4j.requestExecutor` on the request thread while the filter is active. How often applications do that was not measured.
