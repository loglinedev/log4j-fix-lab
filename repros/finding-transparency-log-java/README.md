# Finding: a C2SP tiled transparency log written in Java (prototype)

Status: prototype, not filed upstream. Measured 2026-12-28 on Java 17.0.14 and Go 1.26.0 with `golang.org/x/mod` v0.44.0.

## What it checks

`probe.TLog` (one file, no dependencies) writes a transparency log in the layout of [c2sp.org/tlog-tiles](https://c2sp.org/tlog-tiles): entry bundles, hash tiles and a checkpoint signed as a [signed note](https://c2sp.org/signed-note) with Ed25519. `go-check` reads the same directory with Go's `golang.org/x/mod/sumdb/note` and `sumdb/tlog` packages and compares.

## Command

```bash
./run.sh
ENTRIES=1000 ./run.sh
```

## Result (70,000 entries, then 5,000 appended)

| Step | Result |
|---|---|
| The signed note example in the specification, verified in Java | verifies |
| RFC 6962 root of the 8 test leaves | `5dc9da79…4328` |
| Tile path of index 1234067 | `tile/0/x001/x234/067`, as in the specification |
| Files for 70,000 entries | 277 hash tiles and 274 entry bundles. The specification's example gives the same 277 tiles. The directory is 5.8 MB after the append |
| Go `note.Open` on the Java checkpoint | signature valid |
| Go `tlog.TreeHash` over the Java entry bundles | equals the checkpoint root |
| Go `tlog.ReadTileData` against the Java hash tiles | all 277 byte-identical (296 after the append) |
| One byte changed in entry bundle 3 | Java and Go both fail |
| Key holder cuts the log to 60,000 entries and signs again | passes alone, fails against the checkpoint pinned at 70,000 ("log shrank") |
| Key holder rewrites entry 10 and signs the whole log again | passes alone, fails against the pinned checkpoint ("first 70000 entries differ") |

Whole run: about 5 seconds.

## What it does not do

- No consistency or inclusion proofs. The check against the pinned checkpoint recomputes the whole tree.
- No witness protocol, no cosignatures, no HTTP serving.
- The whole log is rewritten on each append. Nothing is tested for a crash between writing tiles and the checkpoint.
- The private key is a plain file.
- Go's `sumdb/tlog` is the Go module checksum database library. The C2SP path layout was applied in `go-check/main.go` by hand. Tessera was not run.
