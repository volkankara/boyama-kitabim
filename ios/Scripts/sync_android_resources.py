#!/usr/bin/env python3
"""Puts the Android app's drawings, texts and the server pairing into the iOS bundle."""
import json
import os
import re
import shutil
import sys
from pathlib import Path
from xml.etree import ElementTree

root, bundle = Path(sys.argv[1]), Path(sys.argv[2])
main = root / "app/src/main"


def text(node):
    value = " ".join("".join(node.itertext()).split())
    value = re.sub(r"\\(.)", lambda m: {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), value)
    return re.sub(r"%(\d+\$)?s", r"%\1@", value)


resources = ElementTree.parse(main / "res/values/strings.xml").getroot()
strings = {node.get("name"): text(node) for node in resources.iter("string")}
for plural in resources.iter("plurals"):
    strings[plural.get("name")] = text(plural.find("item[@quantity='other']"))
prompt = (root / "app/src/live/java/com/boyamakitabim/app/conversion/http/CartoonPrompt.kt").read_text("utf-8")
strings["cartoon_prompt"] = re.search(r'"""(.*?)"""', prompt, re.S).group(1)
palette = [text(item) for item in resources.find("string-array[@name='palette_names']")]

entry = re.compile(
    r"^\s+([A-Z0-9_]+)\(TemplateCategory\.([A-Z]+), R\.string\.(\w+), R\.drawable\.(\w+)(, true)?\)[,;]", re.M)
source = (main / "java/com/boyamakitabim/app/templates/TemplateCatalog.kt").read_text("utf-8")
catalog = [{"id": name, "category": category, "title": strings[title], "drawing": drawing, "detailed": bool(detailed)}
           for name, category, title, drawing, detailed in entry.findall(source)]
if not catalog:
    sys.exit("TemplateCatalog.kt içinde şablon bulunamadı.")

templates = bundle / "templates"
shutil.rmtree(templates, ignore_errors=True)
templates.mkdir(parents=True)
for page in catalog:
    shutil.copy(main / "res/drawable" / (page["drawing"] + ".xml"), templates)

connection = {}
# BOYAMA_CONNECTION, given as an xcodebuild setting, selects another server's pairing.
pairing = root / (os.environ.get("BOYAMA_CONNECTION") or "server/connection.properties")
if pairing.is_file():
    connection = dict(line.split("=", 1) for line in pairing.read_text("ascii").splitlines() if "=" in line)
else:
    print(f"warning: {pairing} yok; dönüştürme sunucusu eşlenmedi.")

for name, value in (("strings", strings), ("palette", palette), ("catalog", catalog), ("connection", connection)):
    (bundle / (name + ".json")).write_text(json.dumps(value, ensure_ascii=False), "utf-8")
