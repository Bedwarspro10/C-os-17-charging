#!/usr/bin/env python3
"""Decode an Oppo/ColorOS .coz effect into plain JSON + GLSL.

A .coz is a ZIP (method=store) with one entry called "data".  The entry is the 2 characters
"CO" followed by base64 of a UTF-8 JSON document ("SampleScene").  The JSON holds the GLSL ES 3.00
vertex/fragment shader, every uniform default and the keyframe animation (cubic-bezier eased).

usage: python3 decode_coz.py effect.coz [outdir]
"""
import base64, json, sys, zipfile, pathlib

src = pathlib.Path(sys.argv[1])
out = pathlib.Path(sys.argv[2] if len(sys.argv) > 2 else ".")
out.mkdir(parents=True, exist_ok=True)
raw = zipfile.ZipFile(src).read("data").decode()
assert raw.startswith("CO"), "not a .coz payload"
doc = json.loads(base64.b64decode(raw[2:]))
(out / (src.stem + ".json")).write_text(json.dumps(doc, indent=1))
for i, r in enumerate(doc["layers"][0]["render"]):
    (out / f"{src.stem}.{i}.frag").write_text(r["fs"])
    (out / f"{src.stem}.{i}.vert").write_text(r["vs"])
print("written to", out)
