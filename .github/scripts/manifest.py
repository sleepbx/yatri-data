"""Checks a data pack and writes manifest.json next to it.

The app reads the manifest first, downloads the pack only when generatedAt is new,
and imports it only if its size and SHA-256 match, so a broken upload never replaces
good data. Refuses packs that look wrong (too few places) so they are never published.
"""
import gzip, hashlib, json, os, sys

pack_path, out_path = sys.argv[1], sys.argv[2]
raw = open(pack_path, "rb").read()
text = gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw
pack = json.loads(text)
places, dishes = len(pack.get("places", [])), len(pack.get("dishes", []))
if places < 10000 or dishes < 500:
    sys.exit(f"Pack looks incomplete ({places} places, {dishes} dishes); not publishing")
manifest = {
    "schema": pack.get("schema", 1),
    "generatedAt": pack["generatedAt"],
    "file": os.path.basename(pack_path),
    "size": len(raw),
    "sha256": hashlib.sha256(raw).hexdigest(),
    "places": places,
    "dishes": dishes,
}
json.dump(manifest, open(out_path, "w"), indent=2)
print(json.dumps(manifest))
