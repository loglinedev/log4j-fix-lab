import collections
import sys

rows = collections.OrderedDict()
failed = collections.Counter()
with open(sys.argv[1]) as handle:
    next(handle)
    for line in handle:
        parts = line.rstrip("\n").split("\t")
        key = (parts[0], parts[1], parts[2])
        if parts[3] == "FAILED":
            failed[key] += 1
            rows.setdefault(key, [])
            continue
        rows.setdefault(key, []).append([float(x) for x in parts[3:]])


def span(values, scale=1.0, digits=0):
    low, high = min(values) / scale, max(values) / scale
    if round(low, digits) == round(high, digits):
        return f"{low:.{digits}f}"
    return f"{low:.{digits}f}-{high:.{digits}f}"


header = ["config", "threads", "runs", "lost events", "hand-over ms", "drained ms", "B/event", "p50 us", "p99 us", "p99.9 us", "max ms", "heap held MB"]
print(" | ".join(header))
for (config, kind, count), runs in rows.items():
    label = f"{kind} {count}"
    if not runs:
        print(" | ".join([config, label, f"0 ({failed[(config, kind, count)]} failed)"]))
        continue
    columns = list(zip(*runs))
    lost = [events - written for events, written in zip(columns[0], columns[1])]
    done = str(len(runs)) + (f" ({failed[(config, kind, count)]} failed)" if failed[(config, kind, count)] else "")
    print(" | ".join([
        config,
        label,
        done,
        span(lost),
        span(columns[2]),
        span(columns[3]),
        span(columns[4]),
        span(columns[5], 1e3, 1),
        span(columns[6], 1e3, 1),
        span(columns[7], 1e3, 1),
        span(columns[8], 1e6, 0),
        span(columns[9]),
    ]))
