import collections, sys

def load(p):
    ran = collections.defaultdict(list)
    for line in open(p):
        ex, jdk, cls, name, st = line.rstrip("\n").split("\t")
        if st != "skipped":
            ran[(cls, name)].append("%s on %s" % (ex, jdk))
    return ran

a, b = load(sys.argv[1]), load(sys.argv[2])
print("test methods run: base %d, head %d" % (len(a), len(b)))
print("run at base, not run at head: %d" % len(set(a) - set(b)))
for k in sorted(set(a) - set(b)): print("  - %s#%s (%s)" % (k + (", ".join(a[k]),)))
print("run at head, not run at base: %d" % len(set(b) - set(a)))
for k in sorted(set(b) - set(a)): print("  - %s#%s (%s)" % (k + (", ".join(b[k]),)))
for label, d in (("base", a), ("head", b)):
    twice = {k: v for k, v in d.items() if len(v) > 1}
    print("run more than once at %s: %d" % (label, len(twice)))
    for k in sorted(twice): print("  - %s#%s (%s)" % (k + (", ".join(twice[k]),)))
moved = [k for k in set(a) & set(b) if sorted(a[k]) != sorted(b[k])]
print("run on a different execution or JDK at head: %d" % len(moved))
for k in sorted(moved): print("  - %s#%s: %s -> %s" % (k + (", ".join(a[k]), ", ".join(b[k]))))
