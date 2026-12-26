# Issue #3173: `DefaultMergeStrategy`, problem merging filters

**Verdict: reproduced on 2.26.1 (and on the reporter's 2.24.1) for item 1, the dropped filter children. PR #4478
head `586fbc0a16` fixes item 1. Item 2, the nested `CompositeFilter`, is also reproduced on 2.24.1 and 2.26.1 and
is unchanged by the PR head (the PR does not claim it).**

Written by hand in the standard layout, from the same reproduction as `../pr-4478/`. The reporter gave no
command, only the two configuration shapes; they are used unchanged where they are real XML.

```bash
log4j-issue-3173-repro/run.sh 2.24.1
log4j-issue-3173-repro/run.sh 2.26.1
log4j-issue-3173-repro/run.sh head log4j-issue-3173-repro/target/head-jars-586fbc0a16 pr-4478-head-586fbc0a16
```

Each scenario starts Log4j with `log4j2.configurationFile=<S>-base.xml,<S>-override.xml` (files in `configs/`),
prints the merged filter and logs alice DEBUG, bob DEBUG, bob INFO, unknown INFO, unknown ERROR.

Reporter's input, unchanged, as `configs/R1-override.xml` (merged onto a base with one `ThresholdFilter`):

```xml
<Configuration>
  <DynamicThresholdFilter key="loginId" defaultThreshold="ERROR"> 
    <KeyValuePair key="alice" value="DEBUG"/> 
    <KeyValuePair key="bob" value="INFO"/> 
  </DynamicThresholdFilter>
</Configuration>
```

The reporter's second example uses the placeholders `<CompositeFilter>`, `<Filter1/>` to `<Filter4/>`; R2 is the
same shape with the real element `<Filters>` and four real filters.

| Scenario | 2.24.1 | 2.26.1 | PR #4478 head `586fbc0a16` |
|---|---|---|---|
| R1 reporter item 1: one filter + `DynamicThresholdFilter` with two `KeyValuePair` | level map empty, only `unknown ERROR` logged | same | map `{bob=INFO, alice=DEBUG}`; alice DEBUG, bob INFO, unknown ERROR logged |
| R2 reporter item 2: `<Filters>` of two + `<Filters>` of two | `Filters[A \| B \| Filters[C \| D]]`, nested | same | same, not changed by the PR |
| M1 minimal: one filter + `ThreadContextMapFilter onMatch="DENY"` with one `KeyValuePair` | 2 status errors, the deny filter is dropped, bob's events logged | same | filter kept, bob's events denied |

Mechanism: `DefaultMergeStrategy.updateFilterNode`, the branch taken when the target holds one plain filter,
built the node for the incoming filter with `getAttributes().putAll(...)` and no `getChildren().addAll(...)`.
The children are the filter's settings, so it was built empty (R1) or rejected by its own factory (M1).
Present since the class was written (`bb64f45773`, 2016, Log4j 2.6).

Outputs: `output/2.24.1/`, `output/2.26.1/`, `output/pr-4478-head-586fbc0a16/`.
