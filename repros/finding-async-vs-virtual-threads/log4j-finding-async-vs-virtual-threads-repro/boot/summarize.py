import collections
import sys

rows = collections.OrderedDict()
with open(sys.argv[1]) as handle:
    next(handle)
    for line in handle:
        parts = line.rstrip("\n").split("\t")
        key = (parts[0], parts[1])
        rows.setdefault(key, [])
        if parts[2] != "FAILED":
            rows[key].append([float(x or 0) for x in parts[2:]])


def span(values, digits=0):
    low, high = min(values), max(values)
    if round(low, digits) == round(high, digits):
        return f"{low:.{digits}f}"
    return f"{low:.{digits}f}-{high:.{digits}f}"


print(" | ".join(["logging", "virtual threads", "runs", "requests/s", "mean ms", "p99 ms", "failed", "server CPU us/request"] ))
for (config, virtual), runs in rows.items():
    if not runs:
        print(" | ".join([config, virtual, "0 (failed)"]))
        continue
    columns = list(zip(*runs))
    print(" | ".join([config, virtual, str(len(runs)), span(columns[0]), span(columns[1], 2), span(columns[2]), span(columns[3]), span(columns[4], 1)]))
