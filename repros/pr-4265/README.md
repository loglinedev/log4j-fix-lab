# PR #4265 — Document location restrictions on Log4j 1 external entities

**workout: not applicable: documentation only.** The diff is one `[NOTE]` in `src/site/antora/modules/ROOT/pages/migrate-from-log4j1.adoc` (+7) and, in `log4j-1.2-api/…/xml/XmlConfiguration.java` (+7), a `java.net.URI` import and one `<p>` of class Javadoc; no executable line changes.
**PR state:** MERGED into `2.x` on 2026-09-17, merge commit `858d7ebf5e1365e7adff76f13944e11363291c32`
**First release with it:** unreleased (`git tag --contains 858d7ebf5` is empty; the merge commit is an ancestor of `origin/2.x` `4a6005db8f`)
**Review file:** the maintainer's private review notes
**Linked issue:** none (`closingIssuesReferences` is empty), so no issue folder

https://github.com/apache/logging-log4j2/pull/4265

Checked 2026-12-04 with `git show 858d7ebf5 -- log4j-1.2-api`: the only non-comment line is `import java.net.URI;`,
used by the Javadoc `{@link ConfigurationSource#fromUri(URI)}`.

## Where the documented behaviour is run

The behaviour this PR documents was added by #4198 and is run in `../pr-4198/`. The merged sentence is
"external entities … can only be retrieved from local files or over the protocols allowed by the
`log4j2.configurationAllowedProtocols` configuration property". The rows of `../pr-4198/README.md` that
show it on 2.x `4a6005db8f`:

| Part of the sentence | Case in `../pr-4198/` | Observed on 2.x `4a6005db8f` |
|---|---|---|
| "from local files" | 3, 4 | a `file:` entity is resolved, in the configuration's directory and in another one |
| local files are not gated by the property | 10, 11 | the `file:` entity is still resolved with `_none` and with `http` only |
| "over the protocols allowed by" the property | 6, 7 | `http` is refused by default, the loopback server is not contacted |
| | 9 | with `http` allowed, the loopback server receives `GET /fragment-http.xml` |

So the wording as merged matches the runs. The title's "location restrictions" is a protocol restriction;
no run shows a restriction on the directory of a local file.

## Against the review file

Nothing contradicted. The review's `_none` result (a `file:` entity still resolved) is case 10.

## Not run

The Antora site build and `javadoc:javadoc` (rendering of the note and of the `{@link}`).
