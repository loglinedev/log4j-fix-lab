import collections
import gzip
import os
import re
import sys

directory = sys.argv[1]
first_last = {}
for name in sorted(os.listdir(directory)):
    path = os.path.join(directory, name)
    opener = gzip.open if name.endswith(".gz") else open
    numbers = []
    with opener(path, "rt") as handle:
        for line in handle:
            numbers.append(int(line.split("  -  ", 1)[0]))
    first_last[name] = (numbers[0], numbers[-1], len(numbers)) if numbers else (0, 0, 0)

per_stamp = collections.Counter()
for name in first_last:
    match = re.match(r"app\.(\d\d-\d\d-\d{4}-\d\d-\d\d-\d\d)\.(\d+)\.log", name)
    if match:
        per_stamp[match.group(1)] += 1
print("files per %d stamp:", dict(sorted(per_stamp.items())))

ordered = sorted((value[0], value[1], value[2], name) for name, value in first_last.items() if value[2])
expected = 1
gaps = 0
for first, last, count, name in ordered:
    if first != expected:
        gaps += 1
        if gaps <= 12:
            print("gap: events %d to %d are in no file; next file %s holds %d to %d" % (expected, first - 1, name, first, last))
    expected = last + 1
print("gaps:", gaps, "files:", len(ordered), "last event on disk:", expected - 1)
