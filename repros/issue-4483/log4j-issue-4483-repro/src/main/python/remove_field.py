import re
import sys

source, target, mode = sys.argv[1:4]
text = open(source).read()
text, declared = re.subn(r"^[ \t]*private volatile Date lastRollDate;\n", "", text, flags=re.M)
if mode == "all-writes":
    text = re.sub(r"^[ \t]*if \(future != null\) \{\n[ \t]*lastRollDate = [^;\n]*;\n[ \t]*\}\n", "", text, flags=re.M)
    text = re.sub(r"^[ \t]*lastRollDate = [^;\n]*;\n", "", text, flags=re.M)
open(target, "w").write(text)
left = [(n + 1, line.strip()) for n, line in enumerate(text.split("\n")) if "lastRollDate" in line]
print("declaration removed: %d, mode %s, uses left: %d" % (declared, mode, len(left)))
for n, line in left:
    kind = "WRITE" if re.match(r"lastRollDate = ", line) else "READ"
    print("  %s line %d: %s" % (kind, n, line))
