import sys
rows, cells, data = [], [], {}
for line in open(sys.argv[1], encoding="utf-8"):
    parts = line.rstrip("\n").split("\t")
    if len(parts) < 3:
        continue
    cell, key, value = parts[0], parts[1], "\t".join(parts[2:])
    if cell not in cells:
        cells.append(cell)
    if key not in rows:
        rows.append(key)
    data[(key, cell)] = value
print("| Case | " + " | ".join(cells) + " | Cells agree |")
print("|---|" + "---|" * (len(cells) + 1))
for key in rows:
    values = [data.get((key, c), "-") for c in cells]
    present = {v for v in values if v != "-"}
    agree = "yes" if len(present) <= 1 else "**NO**"
    print("| `" + key.replace("|", "/") + "` | " + " | ".join(v.replace("|", "/") for v in values) + " | " + agree + " |")
