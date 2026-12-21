#!/usr/bin/env python3
"""Puts each place in its state or province from where it is on the map.

Usage: states.py ADMIN1.geojson PACK.json.gz
Uses Natural Earth's admin-1 borders (public domain), so it works offline for every
country. A place inside a border gets that state as its region (the app groups places by
region); a finer area it had, like a district, is kept as a tag so search still finds it.
The pack is rewritten in place. Places outside every border are left as they were.
"""
import gzip, json, sys

def rings(geom):
    t, c = geom["type"], geom["coordinates"]
    return [c] if t == "Polygon" else c if t == "MultiPolygon" else []

def inside(x, y, ring):
    n, ok, j = len(ring), False, len(ring) - 1
    for i in range(n):
        xi, yi = ring[i][0], ring[i][1]; xj, yj = ring[j][0], ring[j][1]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            ok = not ok
        j = i
    return ok

def main(admin1, pack_path):
    shapes = []
    for f in json.load(open(admin1))["features"]:
        name = f["properties"].get("name") or ""
        if not name or not f.get("geometry"):
            continue
        for poly in rings(f["geometry"]):
            outer = poly[0]
            xs = [p[0] for p in outer]; ys = [p[1] for p in outer]
            shapes.append((min(xs), min(ys), max(xs), max(ys), poly, name, f["properties"].get("admin") or ""))
    # A coarse grid so each place only checks the borders near it.
    grid = {}
    for k, s in enumerate(shapes):
        for gx in range(int(s[0] // 5), int(s[2] // 5) + 1):
            for gy in range(int(s[1] // 5), int(s[3] // 5) + 1):
                grid.setdefault((gx, gy), []).append(k)
    pack = json.load(gzip.open(pack_path))
    placed = 0
    for p in pack["places"]:
        x, y = p["lon"], p["lat"]
        for k in grid.get((int(x // 5), int(y // 5)), []):
            x0, y0, x1, y1, poly, name, country = shapes[k]
            if x0 <= x <= x1 and y0 <= y <= y1 and inside(x, y, poly[0]) and not any(inside(x, y, h) for h in poly[1:]):
                old = p.get("region")
                if old and old != name and old not in p.get("tags", []):
                    p.setdefault("tags", []).append(old)
                p["region"] = name
                if not p.get("country") and country: p["country"] = country
                placed += 1
                break
    with gzip.open(pack_path, "wt", encoding="utf-8") as out:
        json.dump(pack, out, ensure_ascii=False, separators=(",", ":"))
    print(f"States: {placed} of {len(pack['places'])} places placed in a state or province")

if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
