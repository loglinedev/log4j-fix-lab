I ran this PR and the alternative from the review behind `AsyncAppender` on Log4j 2.26.1 and 2.20.0: the `MementoMessage` concern is real, the PR loses the template there while `9.x.x` at `7f89bdcab` keeps it. The alternative helper fixes that but drops the event `message` for every plain-text call, with or without `AsyncAppender`. Adding `|| message instanceof MementoMessage` to the existing `ReusableMessage` branch fixes both, and the map, structured-data and object rows stay fixed.

| Behind `AsyncAppender` | `9.x.x` base | This PR | Review alternative | PR + `MementoMessage` |
|---|---|---|---|---|
| `info("user {} did {}", "a", 1)` template / params | kept | lost | kept | kept |
| `info("plain text")` event `message` | kept | lost | lost | kept |
| `info(new ObjectMessage(42))` template | `42` | absent | absent | absent |
