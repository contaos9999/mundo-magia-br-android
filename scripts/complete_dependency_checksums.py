#!/usr/bin/env python3
"""Record the checksums of every description file (.module or .pom) the resolver may read.

Gradle writes down only the versions it visited in that run, and the order changes with its version and
with the state of the cache. A version that is merely named by a library, and then replaced by a newer
one, may or may not be read. This follows the names until nothing is missing. It adds lines, and never
changes a checksum that is already there. Run it after `gradle --write-verification-metadata sha256 ...`.
"""
import hashlib
import json
import re
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

NS = "https://schema.gradle.org/dependency-verification"
GOOGLE = "https://dl.google.com/dl/android/maven2/"
# Google's mirror of Maven Central, as in the automated checks: Central itself limits the number of requests.
CENTRAL = "https://maven-central.storage-download.googleapis.com/maven2/"
# Same split as maven-mirror.init.gradle: Google's groups come from Google only.
GOOGLE_GROUP = re.compile(r"androidx\..*|com\.android(\..*)?|com\.google\.android(\..*)?|com\.google\.testing\.platform")
EXACT = re.compile(r"[0-9A-Za-z][0-9A-Za-z._-]*")


def fetch(key):
    """The file Gradle reads for this version, as (name, bytes), or None when it is not published."""
    group, name, version = key
    base = GOOGLE if GOOGLE_GROUP.fullmatch(group) else CENTRAL
    for suffix in (".module", ".pom"):
        file = f"{name}-{version}{suffix}"
        url = f"{base}{group.replace('.', '/')}/{name}/{version}/{file}"
        for attempt in range(3):
            try:
                with urllib.request.urlopen(url, timeout=30) as answer:
                    return file, answer.read()
            except urllib.error.HTTPError as error:
                if error.code == 404:
                    break
                if attempt == 2:
                    raise
                time.sleep(2 + 3 * attempt)
            except OSError:
                if attempt == 2:
                    raise
    return None


def named(file, data):
    """(libraries, parents) named by a description file."""
    found, parents = set(), set()
    if file.endswith(".module"):
        for variant in json.loads(data).get("variants", []):
            elsewhere = variant.get("available-at")
            if elsewhere:
                found.add((elsewhere["group"], elsewhere["module"], elsewhere["version"]))
            for item in variant.get("dependencies", []) + variant.get("dependencyConstraints", []):
                version = item.get("version", {})
                found.add((item["group"], item["module"], version.get("requires") or version.get("strictly") or version.get("prefers") or ""))
    else:
        text = data.decode("utf-8", "replace")
        for tag, into in (("dependency", found), ("parent", parents)):
            for block in re.findall(rf"<{tag}>(.*?)</{tag}>", text, re.S):
                field = dict(re.findall(r"<(groupId|artifactId|version)>\s*([^<]*?)\s*<", block))
                into.add((field.get("groupId", ""), field.get("artifactId", ""), field.get("version", "").strip("[]")))
    return ({k for k in s if all(EXACT.fullmatch(part) for part in k)} for s in (found, parents))


def complete(path, fetch=fetch):
    ET.register_namespace("", NS)
    ET.register_namespace("xsi", "http://www.w3.org/2001/XMLSchema-instance")
    tree = ET.parse(path)
    components = tree.getroot().find(f"{{{NS}}}components")
    recorded = {(c.get("group"), c.get("name"), c.get("version")) for c in components}
    modules = {key[:2] for key in recorded}
    added, absent, seen, wave = {}, [], set(), set(recorded)
    with ThreadPoolExecutor(12) as pool:
        while wave:
            seen |= wave
            following = set()
            order = sorted(wave)
            for key, got in zip(order, pool.map(fetch, order)):
                if got is None:
                    if key not in recorded:
                        absent.append(key)
                    continue
                file, data = got
                if key not in recorded:
                    added[key] = (file, hashlib.sha256(data).hexdigest())
                dependencies, parents = named(file, data)
                following |= {k for k in dependencies if k[:2] in modules} | parents
            wave = following - seen
    for (group, name, version), (file, digest) in added.items():
        component = ET.SubElement(components, f"{{{NS}}}component", group=group, name=name, version=version)
        artifact = ET.SubElement(component, f"{{{NS}}}artifact", name=file)
        ET.SubElement(artifact, f"{{{NS}}}sha256", value=digest, origin="Published description file")
    components[:] = sorted(components, key=lambda c: (c.get("group"), c.get("name"), c.get("version")))
    ET.indent(tree, "   ")
    text = ET.tostring(tree.getroot(), encoding="unicode", short_empty_elements=True).replace(" />", "/>")
    Path(path).write_text('<?xml version="1.0" encoding="UTF-8"?>\n' + text + "\n", encoding="utf-8")
    return added, absent


if __name__ == "__main__":
    target = sys.argv[1] if len(sys.argv) > 1 else Path(__file__).resolve().parents[1] / "gradle/verification-metadata.xml"
    new, missing = complete(target)
    print(f"{len(new)} versions added; {len(missing)} named but not published")
    for key in missing:
        print("not published:", ":".join(key))
