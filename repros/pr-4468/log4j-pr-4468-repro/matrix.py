"""Compiles the consumer with javac -Xlint:all -Werror against one staged build, once per classpath variant."""
import json
import os
import re
import subprocess
import sys
import tempfile

label = sys.argv[1]
here = os.path.dirname(os.path.abspath(__file__))
stage = os.path.join(here, "target", "stage", label)
m2 = os.path.expanduser("~/.m2/repository")
javac = os.path.join(os.environ["JAVA_HOME"], "bin", "javac")
version = "3.0.0-SNAPSHOT"
log4j = [os.path.join(stage, "%s-%s.jar" % (m, version)) for m in ("log4j-core", "log4j-kit", "log4j-plugins")]
log4j.append(os.path.join(m2, "org/apache/logging/log4j/log4j-api/2.26.1/log4j-api-2.26.1.jar"))
spotbugs = ("com.github.spotbugs", "spotbugs-annotations", "4.10.4")


def jar_of(lib):
    group, artifact, ver = lib
    return os.path.join(m2, group.replace(".", "/"), artifact, ver, "%s-%s.jar" % (artifact, ver))


def published():
    path = os.path.join(stage, "log4j-core.module.json")
    if not os.path.exists(path):
        return []
    variant = [v for v in json.load(open(path))["variants"] if v["name"] == "apiElements"][0]
    return [(d["group"], d["module"], d["version"]["requires"]) for d in variant["dependencies"]
            if d["group"] != "org.apache.logging.log4j"]


def compile_with(libs, modular):
    jars = log4j + [jar_of(lib) for lib in libs]
    sources = [os.path.join(here, "src/main/java/Consumer.java")]
    with tempfile.TemporaryDirectory() as out:
        cmd = [javac, "-Xlint:all", "-Werror", "-d", out]
        if modular:
            cmd += ["--module-path", os.pathsep.join(jars)]
            sources.append(os.path.join(here, "src/jpms/module-info.java"))
        else:
            cmd += ["-cp", os.pathsep.join(jars)]
        run = subprocess.run(cmd + sources, capture_output=True, text=True)
    text = (run.stdout + run.stderr)[:20000]
    missing = sorted(set(re.findall(r"class file for (\S+) not found", text)))
    warnings = len(re.findall(r"warning: ", text))
    return run.returncode, warnings, missing, text


libs = published()
variants = [("as published", libs)]
variants += [("without " + lib[1], [x for x in libs if x != lib]) for lib in libs]
if spotbugs not in libs:
    variants.append(("as published plus spotbugs-annotations", libs + [spotbugs]))
five = [("org.jspecify", "jspecify", "1.0.1"), ("biz.aQute.bnd", "biz.aQute.bnd.annotation", "7.4.0"),
        ("com.google.errorprone", "error_prone_annotations", "2.38.0"),
        ("org.osgi", "org.osgi.annotation.bundle", "2.0.0"), ("org.osgi", "org.osgi.annotation.versioning", "1.1.2")]
variants.append(("consumer adds the five 2.x libraries itself", five))
variants.append(("consumer adds the five and spotbugs itself", five + [spotbugs]))
print("## %s: log4j-core module file lists %d annotation libraries: %s" % (label, len(libs), " ".join(l[1] for l in libs) or "none"))
for modular in (False, True):
    print("### %s" % ("module path, module-info requires log4j core and plugins" if modular else "class path"))
    for name, chosen in variants:
        rc, warnings, missing, text = compile_with(chosen, modular)
        print("%-45s javac exit %d  warnings %d  missing %s" % (name, rc, warnings, " ".join(missing) or "-"))
        if name == "as published" and rc != 0:
            print("\n".join("    " + line[:230] for line in text.splitlines()[:8]))
