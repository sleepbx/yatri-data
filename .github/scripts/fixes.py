#!/usr/bin/env python3
"""Corrects known data problems in a pack, in place.

Usage: fixes.py PACK.json.gz
- A dish whose name or description names fish or seafood is never marked veg.
- Places in Antarctica are dropped (glaciers nobody can visit).
- Chocolates and sweets: one entry per name and one per photo, the best-known kept.
- Islands are nature, not beaches, unless their name says beach or coast.
- Dams rank far below real sights, so a state's top places are what people visit.
- The same place twice (same name, under 3 km apart) is kept once, the better-known one.
"""
import math
import gzip, json, re, sys

SEA = re.compile(r"\b(eel|unagi|unadon|sardines?|sarde|fish|prawns?|shrimps?|crabs?|lobsters?|squid|octopus|tuna|salmon|anchov(y|ies)|clams?|mussels?|oysters?|cod|mackerel|sashimi|seafood|kingfish|pomfret|hilsa)\b", re.I)
CHICKEN = re.compile(r"\bchicken\b", re.I)
MUTTON = re.compile(r"\b(mutton|lamb|goat)\b", re.I)

def main(path):
    pack = json.load(gzip.open(path))
    fixed = 0
    for d in pack["dishes"]:
        text = d["name"] + " " + d.get("summary", "")
        prot = d.get("proteins") or []
        if prot in ([], ["VEG"]):
            new = ["SEAFOOD"] if SEA.search(text) else ["CHICKEN"] if CHICKEN.search(text) else ["MUTTON"] if MUTTON.search(text) else prot
            if new != prot:
                d["proteins"] = new; fixed += 1
    seen_names, seen_photos, kept, dupes = set(), set(), [], 0
    for d in sorted(pack["dishes"], key=lambda x: -x.get("popularity", 0)):
        if d.get("kind") == "sweet":
            key = re.sub(r"[^a-z0-9]", "", d["name"].lower())
            photo = d.get("imageUrl")
            if key in seen_names or (photo and photo in seen_photos):
                dupes += 1; continue
            seen_names.add(key)
            if photo: seen_photos.add(photo)
        kept.append(d)
    pack["dishes"] = kept
    before = len(pack["places"])
    pack["places"] = [p for p in pack["places"] if p["lat"] > -60 and p.get("country") != "Antarctica"]
    islands = dams = 0
    for p in pack["places"]:
        name, summ = p["name"].lower(), p.get("summary", "").lower()
        if p["kind"] == "BEACH" and re.search(r"\bisland|\barchipelago", summ + " " + name) and not re.search(r"beach|coast|shore|bay|lagoon", name):
            p["kind"] = "NATURE"; islands += 1
        if re.search(r"\b(dam|barrage|reservoir|weir|anicut)\b", name) or re.search(r"^(dam|barrage|reservoir)\b", summ):
            if "dam" not in p.get("tags", []):  # once only, so weekly runs don't keep lowering it
                p["popularity"] = round(p.get("popularity", 0) * 0.25, 4)
                p.setdefault("tags", []).append("dam")
                dams += 1
    def km(a, b):
        return math.hypot((a["lat"] - b["lat"]) * 111, (a["lon"] - b["lon"]) * 111 * math.cos(math.radians(a["lat"])))
    by_name, out, merged = {}, [], 0
    for p in sorted(pack["places"], key=lambda x: -x.get("popularity", 0)):
        key = re.sub(r"[^a-z0-9]", "", p["name"].lower())
        twin = next((q for q in by_name.get(key, []) if km(p, q) < 3), None)
        if twin is not None:
            for t in p.get("tags", []):
                if t not in twin.setdefault("tags", []): twin["tags"].append(t)
            if not twin.get("imageUrl") and p.get("imageUrl"):
                twin["imageUrl"] = p["imageUrl"]; twin["attribution"] = p.get("attribution", twin.get("attribution", ""))
            if len(p.get("summary", "")) > len(twin.get("summary", "")): twin["summary"] = p["summary"]
            merged += 1; continue
        by_name.setdefault(key, []).append(p); out.append(p)
    pack["places"] = out
    with gzip.open(path, "wt", encoding="utf-8") as out:
        json.dump(pack, out, ensure_ascii=False, separators=(",", ":"))
    print(f"Fixes: {fixed} dish tags corrected, {dupes} repeated sweets dropped, {before - len(pack['places']) - merged} Antarctic places dropped, "
          f"{islands} islands moved from beaches to nature, {dams} dams ranked lower, {merged} repeated places merged")

if __name__ == "__main__":
    main(sys.argv[1])
