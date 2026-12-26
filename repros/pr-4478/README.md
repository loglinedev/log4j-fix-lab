# PR #4478: preserve child settings when merging filters (#3173)

Written by hand in the standard layout: `oss run … pr 4478 --checkout` makes its own throwaway worktree, and this
run already had one at `~/apache/log4j-wt/pr4478`. The release runs resolve jars from Maven Central. The head run
uses `log4j-api` and `log4j-core` built from the PR head in that worktree and copied to
`log4j-pr-4478-repro/target/head-jars-586fbc0a16/` (never `~/.m2` snapshots). To rebuild them: check out
`586fbc0a16`, `./mvnw -pl log4j-core -am package -DskipTests`, copy the two jars from `log4j-api/target` and
`log4j-core/target`. `target/suggestion-jars/` is the same head with one argument changed (see S5).

```bash
log4j-pr-4478-repro/run.sh 2.26.1
log4j-pr-4478-repro/run.sh head log4j-pr-4478-repro/target/head-jars-586fbc0a16 pr-head-586fbc0a16
SCENARIOS="S1 S5 S6" log4j-pr-4478-repro/run.sh head log4j-pr-4478-repro/target/suggestion-jars pr-head-plus-logger-suggestion
SCENARIOS=S7 log4j-pr-4478-repro/run.sh 2.26.1 alt-wrap-in-filters-2.26.1
```

Each scenario starts Log4j with `log4j2.configurationFile=<S>-base.xml,<S>-override.xml` (files in `configs/`),
prints the merged filter, then logs five events as `app`: alice DEBUG, bob DEBUG, bob INFO, unknown INFO,
unknown ERROR. The `DynamicThresholdFilter` in the override file has `alice=DEBUG`, `bob=INFO`, default `ERROR`,
so the right output is three lines: alice DEBUG, bob INFO, unknown ERROR.

## 2026-12-04, head `586fbc0a16`

| Scenario | 2.26.1 | PR head `586fbc0a16` |
|---|---|---|
| S1 configuration filter: one `ThresholdFilter` + `DynamicThresholdFilter` with two `KeyValuePair` (the #3173 report) | level map empty; only `unknown ERROR` logged | map `{bob=INFO, alice=DEBUG}`; 3 right lines |
| S2 configuration filter: `<Filters>` of two + `<Filters>` of two | nested `Filters[… \| Filters[…]]`; 3 right lines | same, unchanged |
| S3 configuration filter: one `ThresholdFilter` + `<Filters>` holding the dynamic filter | inner `Filters[]` is empty; all 5 events logged | inner `Filters[DynamicThresholdFilter{…}]`; 3 right lines |
| S4 configuration filter: one `ThresholdFilter` + `ThreadContextMapFilter onMatch="DENY"` for `loginId=bob` | 2 status errors (`key and value pairs must be specified`, `Null object returned`); the deny filter is gone; bob's 2 events logged | filter present; bob's events denied |
| S5 logger `app`: one `ThresholdFilter` + `DynamicThresholdFilter` on the same logger in the override | logger filter is `ThresholdFilter` alone; the override's filter is gone; all 5 logged | **same as 2.26.1, not fixed** |
| S6 logger `app`: `<Filters>` of two + `DynamicThresholdFilter` | merged, map kept; 3 right lines | same |
| S7 (alternative) S1 with the base filter wrapped in `<Filters>` | map kept; 3 right lines | not run, nothing to compare |

Extra runs:

- `output/pr-head-plus-logger-suggestion/`: head with `updateFilterNode(targetNode, …)` instead of
  `updateFilterNode(loggerNode, …)` in the logger merge. S5 then gives
  `Filters[ThresholdFilter(TRACE) | DynamicThresholdFilter(…{bob=INFOalice=DEBUG})]` and the 3 right lines; S1 and S6 unchanged.
- `output/3.0.0-beta3/`: S1 and S5 on the released `log4j-core` 3.0.0-beta3 (with `log4j.configuration.location`;
  the output shows `CompositeConfiguration`, so the real configuration was loaded). Both fail the same way as 2.26.1.

Mechanism: `DefaultMergeStrategy.updateFilterNode` has two branches. When the target already holds a `<Filters>`
node, the incoming filter is copied with its attributes and children. When the target holds one plain filter, a
new `<Filters>` node is built and the incoming filter was copied with attributes only; the PR adds the children
copy there. S5 runs that same second branch from the logger merge, where the new `<Filters>` node is added to
`loggerNode`, a node that is never attached to the tree, so the whole incoming filter is dropped before and
after the PR.

Outputs: `output/2.26.1/`, `output/pr-head-586fbc0a16/`, `output/pr-head-plus-logger-suggestion/`,
`output/alt-wrap-in-filters-2.26.1/`, `output/3.0.0-beta3/`.
