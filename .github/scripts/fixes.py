#!/usr/bin/env python3
"""Corrects known data problems in a pack, in place.

Usage: fixes.py PACK.json.gz
- A dish whose name or description names fish or seafood is never marked veg.
- Places in Antarctica are dropped (glaciers nobody can visit).
"""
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
    before = len(pack["places"])
    pack["places"] = [p for p in pack["places"] if p["lat"] > -60 and p.get("country") != "Antarctica"]
    with gzip.open(path, "wt", encoding="utf-8") as out:
        json.dump(pack, out, ensure_ascii=False, separators=(",", ":"))
    print(f"Fixes: {fixed} dish tags corrected, {before - len(pack['places'])} Antarctic places dropped")

if __name__ == "__main__":
    main(sys.argv[1])
