import glob, os, re, sys
import xml.etree.ElementTree as E

module, log, tsv = sys.argv[1:4]
head = re.compile(r"--- (surefire|failsafe):[^ ]+:(test|integration-test) \(([^)]+)\) @ log4j-api-test ---")
anyhead = re.compile(r"--- [a-z-]+:[^ ]+:[a-z-]+ \([^)]*\) @ ")
per = re.compile(r"Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+).* -- in (\S+)")
tot = re.compile(r"Tests run: (\d+), Failures: (\d+), Errors: (\d+), Skipped: (\d+)\s*$")
execs, cur, build = [], None, "no BUILD line"
for line in open(log, errors="replace"):
    line = line.rstrip("\n")
    m = head.search(line)
    if m:
        cur = {"id": m.group(3), "plugin": m.group(1), "classes": {}, "total": None, "toolchain": None}
        execs.append(cur)
        continue
    if anyhead.search(line):
        cur = None
    if "BUILD SUCCESS" in line or "BUILD FAILURE" in line:
        build = line.split("] ")[-1]
    if cur is None:
        continue
    if "Toolchain in maven-" in line:
        cur["toolchain"] = line.split("JDK[")[-1].rstrip("]")
    m = per.search(line)
    if m:
        cur["classes"][m.group(5)] = tuple(int(x) for x in m.groups()[:4])
        continue
    m = tot.search(line)
    if m:
        cur["total"] = tuple(int(x) for x in m.groups())

groups = {}
for d in ("surefire-reports", "failsafe-reports"):
    for f in sorted(glob.glob(os.path.join(module, "target", d, "TEST-*.xml"))):
        r = E.parse(f).getroot()
        props = {p.get("name"): p.get("value") for p in r.iter("property")}
        cases = list(r.iter("testcase"))
        base = os.path.basename(f)[5:-4]
        name = r.get("name")
        suite = name.split("(")[0].strip()
        suffix = name[len(suite):].strip("() ") if "(" in name else ""
        g = groups.setdefault((d, suffix), {"jdk": set(), "rows": [], "classes": set()})
        if props.get("java.version"):
            g["jdk"].add("%s (%s)" % (props.get("java.version"), props.get("java.home")))
        g["classes"].add(suite)
        for c in cases:
            st = "ran"
            if c.find("skipped") is not None: st = "skipped"
            elif c.find("failure") is not None: st = "failed"
            elif c.find("error") is not None: st = "error"
            g["rows"].append((c.get("classname").split("(")[0], c.get("name"), st))

def match(e):
    d = "surefire-reports" if e["plugin"] == "surefire" else "failsafe-reports"
    want = set(e["classes"])
    if e["plugin"] == "surefire" and e["id"] != "default-test":
        for (gd, suffix), g in groups.items():
            if gd == d and suffix and g["classes"] == want:
                return (suffix, g)
    g = groups.get((d, ""))
    return ("", g) if g else None

print("build: %s" % build)
print()
print("| Execution | Fork JDK (report `java.version`) | Classes | Tests run | Failures | Errors | Skipped |")
print("|---|---|---:|---:|---:|---:|---:|")
out = open(tsv, "w")
for e in execs:
    m = match(e)
    jdk = ", ".join(sorted(m[1]["jdk"])) if m else "no report"
    t = e["total"] or ("-",) * 4
    print("| `%s:%s` | %s | %d | %s | %s | %s | %s |" % (e["plugin"], e["id"], jdk, len(e["classes"]), *t))
    if m:
        for cls, name, st in m[1]["rows"]:
            out.write("\t".join((e["id"], jdk.split(" ")[0], cls, name, st)) + "\n")
out.close()
print()
for e in execs:
    sk = {c: v for c, v in e["classes"].items() if v[3] or v[1] or v[2]}
    print("`%s`: toolchain line: %s" % (e["id"], e["toolchain"] or "none (the JDK that runs Maven)"))
    if len(e["classes"]) <= 12:
        for c, v in sorted(e["classes"].items()):
            print("  - %s: run %d, failures %d, errors %d, skipped %d" % ((c,) + v))
    else:
        print("  - %d classes; with skips, failures or errors:" % len(e["classes"]))
        for c, v in sorted(sk.items()):
            print("    - %s: run %d, failures %d, errors %d, skipped %d" % ((c,) + v))
print()
print("Skipped, failed or errored test methods:")
for line in open(tsv):
    ex, jdk, cls, name, st = line.rstrip("\n").split("\t")
    if st != "ran":
        print("  - [%s, JDK %s] %s#%s: %s" % (ex, jdk, cls, name, st))
