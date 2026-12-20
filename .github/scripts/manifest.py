"""Merges this week's pack with last week's, checks it, and writes manifest.json.

Usage: manifest.py NEW_PACK PREVIOUS_PACK MANIFEST_OUT

The collection only grows: any place or dish in last week's pack that this week's run didn't
fetch (a source was down, a query timed out) is kept. Places fetched again replace their old
copy, so descriptions, photos and best months stay fresh. The merged pack is written back to
NEW_PACK. The app reads the manifest first, downloads the pack only when generatedAt is new, and
imports it only if its size and SHA-256 match, so a broken upload never replaces good data.
A pack that still looks incomplete is refused, so it is never published.
"""
import gzip, hashlib, json, os, sys

new_path, prev_path, out_path = sys.argv[1], sys.argv[2], sys.argv[3]

def load(path):
    raw = open(path, "rb").read()
    return json.loads(gzip.decompress(raw) if raw[:2] == b"\x1f\x8b" else raw)

pack = load(new_path)
if os.path.isfile(prev_path):
    prev = load(prev_path)
    for key in ("places", "dishes"):
        have = {x["id"] for x in pack.get(key, [])}
        kept = [x for x in prev.get(key, []) if x["id"] not in have]
        pack[key] = pack.get(key, []) + kept
        print(f"{key}: {len(have)} fetched this week, {len(kept)} kept from last week")

places, dishes = len(pack.get("places", [])), len(pack.get("dishes", []))
if places < 10000 or dishes < 500:
    sys.exit(f"Pack looks incomplete ({places} places, {dishes} dishes); not publishing")

raw = gzip.compress(json.dumps(pack, ensure_ascii=False, separators=(",", ":")).encode("utf-8"), 9)
open(new_path, "wb").write(raw)
manifest = {
    "schema": pack.get("schema", 1),
    "generatedAt": pack["generatedAt"],
    "file": os.path.basename(new_path),
    "size": len(raw),
    "sha256": hashlib.sha256(raw).hexdigest(),
    "places": places,
    "dishes": dishes,
}
json.dump(manifest, open(out_path, "w"), indent=2)
print(json.dumps(manifest))
