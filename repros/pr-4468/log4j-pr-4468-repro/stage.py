"""Copies the jars, flattened POMs and Gradle module files of one build into target/stage/<label>
and lays the same files out as a file-based Maven repository in target/repo/<label>."""
import os
import re
import shutil
import sys

worktree, label = sys.argv[1], sys.argv[2]
here = os.path.dirname(os.path.abspath(__file__))
version = "3.0.0-SNAPSHOT"
group_dir = "org/apache/logging/log4j"
stage = os.path.join(here, "target", "stage", label)
repo = os.path.join(here, "target", "repo", label, group_dir)
os.makedirs(stage, exist_ok=True)


def artifact_id(pom_text):
    body = re.sub(r"<parent>.*?</parent>", "", pom_text, flags=re.S)
    return re.search(r"<artifactId>([^<]+)</artifactId>", body).group(1)


for module_dir in (".", "log4j-parent", "log4j-kit", "log4j-plugins", "log4j-core"):
    base = os.path.join(worktree, module_dir)
    pom_text = open(os.path.join(base, ".flattened-pom.xml")).read()
    name = artifact_id(pom_text)
    target = os.path.join(repo, name, version)
    os.makedirs(target, exist_ok=True)
    open(os.path.join(target, "%s-%s.pom" % (name, version)), "w").write(pom_text)
    jar = os.path.join(base, "target", "%s-%s.jar" % (name, version))
    module = os.path.join(base, "target", "publications", "maven", "module.json")
    staged = ["pom"]
    if os.path.exists(jar):
        shutil.copy(jar, os.path.join(target, os.path.basename(jar)))
        shutil.copy(jar, os.path.join(stage, os.path.basename(jar)))
        staged.append("jar")
    if os.path.exists(module) and os.path.exists(jar):
        shutil.copy(module, os.path.join(target, "%s-%s.module" % (name, version)))
        shutil.copy(module, os.path.join(stage, "%s.module.json" % name))
        staged.append("module")
    print(label, name, "+".join(staged), "marker" if "published-with-gradle-metadata" in pom_text else "no-marker")
