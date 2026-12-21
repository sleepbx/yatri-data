#!/usr/bin/env python3
"""Adds famous places and everyday dishes that the category searches miss, in place.

Usage: curated.py PACK.json.gz
Each entry is a Wikipedia article. Its Wikidata id, map position, lead photo (free
licence only, on Commons) and first sentences come from Wikipedia's API. A place or dish
already in the pack gets its description and photo filled if they were missing.
"""
import gzip, json, sys, time, urllib.parse, urllib.request

UA = "YatriRobot/0.1 (personal non-commercial app)"
API = "https://en.wikipedia.org/w/api.php"

PLACES = [  # (article, kind, country)
    ("Kerala backwaters", "NATURE", "India"), ("Alappuzha", "CITY", "India"), ("Wayanad district", "HILL", "India"),
    ("Thekkady", "CITY", "India"), ("Kovalam", "BEACH", "India"), ("Varkala Beach", "BEACH", "India"),
    ("Kumarakom", "NATURE", "India"), ("Athirappilly Falls", "NATURE", "India"), ("Munnar", "HILL", "India"),
    ("Padmanabhaswamy Temple", "TEMPLE", "India"), ("Guruvayur Temple", "TEMPLE", "India"), ("Sabarimala", "TEMPLE", "India"),
    ("Charminar", "MONUMENT", "India"), ("Golconda Fort", "FORT", "India"), ("Gateway of India", "MONUMENT", "India"),
    ("Marine Drive, Mumbai", "CITY", "India"), ("Ajanta Caves", "MONUMENT", "India"), ("Ellora Caves", "MONUMENT", "India"),
    ("Marina Beach", "BEACH", "India"), ("Meenakshi Temple", "TEMPLE", "India"), ("Brihadisvara Temple, Thanjavur", "TEMPLE", "India"),
    ("Shore Temple", "TEMPLE", "India"), ("Rameswaram", "TEMPLE", "India"), ("Kanyakumari", "CITY", "India"),
    ("Ooty", "HILL", "India"), ("Kodaikanal", "HILL", "India"), ("Mysore Palace", "MONUMENT", "India"),
    ("Hampi", "MONUMENT", "India"), ("Kodagu district", "HILL", "India"), ("Jog Falls", "NATURE", "India"),
    ("Dudhsagar Falls", "NATURE", "India"), ("Baga Beach", "BEACH", "India"), ("Golden Temple", "TEMPLE", "India"),
    ("Qutb Minar", "MONUMENT", "India"), ("India Gate", "MONUMENT", "India"), ("Red Fort", "FORT", "India"),
    ("Hawa Mahal", "MONUMENT", "India"), ("Amer Fort", "FORT", "India"), ("Mehrangarh", "FORT", "India"),
    ("Lake Pichola", "NATURE", "India"), ("Khajuraho Group of Monuments", "TEMPLE", "India"), ("Konark Sun Temple", "TEMPLE", "India"),
    ("Jagannath Temple, Puri", "TEMPLE", "India"), ("Venkateswara Temple, Tirumala", "TEMPLE", "India"),
    ("Victoria Memorial, Kolkata", "MONUMENT", "India"), ("Howrah Bridge", "MONUMENT", "India"), ("Darjeeling", "HILL", "India"),
    ("Gangtok", "HILL", "India"), ("Pangong Tso", "NATURE", "India"), ("Leh", "HILL", "India"), ("Rishikesh", "CITY", "India"),
    ("Haridwar", "CITY", "India"), ("Kedarnath Temple", "TEMPLE", "India"), ("Badrinath Temple", "TEMPLE", "India"),
    ("Ghats in Varanasi", "TEMPLE", "India"), ("Kashi Vishwanath Temple", "TEMPLE", "India"), ("Valley of Flowers National Park", "PARK", "India"),
    ("Kaziranga National Park", "PARK", "India"), ("Ranthambore National Park", "PARK", "India"), ("Jim Corbett National Park", "PARK", "India"),
    ("Sundarbans", "PARK", "India"), ("Shimla", "HILL", "India"), ("Manali, Himachal Pradesh", "HILL", "India"),
    ("Pashupatinath Temple", "TEMPLE", "Nepal"), ("Boudhanath", "TEMPLE", "Nepal"), ("Fushimi Inari-taisha", "TEMPLE", "Japan"),
    ("Kinkaku-ji", "TEMPLE", "Japan"), ("Sensō-ji", "TEMPLE", "Japan"), ("Mount Fuji", "HILL", "Japan"),
    ("Itsukushima Shrine", "TEMPLE", "Japan"), ("Arashiyama", "NATURE", "Japan"), ("Tōdai-ji", "TEMPLE", "Japan"),
]

DISHES = [  # (article, proteins, country, kind)
    ("Dosa (food)", ["VEG"], "India", None), ("Masala dosa", ["VEG"], "India", None), ("Idli", ["VEG"], "India", None),
    ("Sambar (dish)", ["VEG"], "India", None), ("Medu vada", ["VEG"], "India", None), ("Rasam", ["VEG"], "India", None),
    ("Pongal (dish)", ["VEG"], "India", None), ("Upma", ["VEG"], "India", None), ("Appam", ["VEG"], "India", None),
    ("Puttu", ["VEG"], "India", None), ("Parotta", ["VEG"], "India", None), ("Avial", ["VEG"], "India", None),
    ("Hyderabadi biryani", ["CHICKEN"], "India", None), ("Chicken 65", ["CHICKEN"], "India", None),
    ("Butter chicken", ["CHICKEN"], "India", None), ("Chicken tikka", ["CHICKEN"], "India", None),
    ("Rogan josh", ["MUTTON"], "India", None), ("Fish moilee", ["SEAFOOD"], "India", None), ("Chole bhature", ["VEG"], "India", None),
    ("Pani puri", ["VEG"], "India", None), ("Pav bhaji", ["VEG"], "India", None), ("Vada pav", ["VEG"], "India", None),
    ("Dal makhani", ["VEG"], "India", None), ("Palak paneer", ["VEG"], "India", None), ("Rajma", ["VEG"], "India", None),
    ("Khichdi", ["VEG"], "India", None), ("Dhokla", ["VEG"], "India", None), ("Payasam", ["VEG"], "India", "sweet"),
    ("Gulab jamun", ["VEG"], "India", "sweet"), ("Jalebi", ["VEG"], "India", "sweet"), ("Mysore pak", ["VEG"], "India", "sweet"),
    ("Rasgulla", ["VEG"], "India", "sweet"),
    ("Sushi", ["SEAFOOD"], "Japan", None), ("Ramen", ["CHICKEN"], "Japan", None), ("Tempura", ["SEAFOOD"], "Japan", None),
    ("Udon", ["VEG"], "Japan", None), ("Soba", ["VEG"], "Japan", None), ("Miso soup", ["VEG"], "Japan", None),
    ("Yakitori", ["CHICKEN"], "Japan", None), ("Onigiri", ["VEG"], "Japan", None), ("Okonomiyaki", ["SEAFOOD"], "Japan", None),
    ("Takoyaki", ["SEAFOOD"], "Japan", None), ("Mochi", ["VEG"], "Japan", "sweet"),
    ("Pad thai", ["SEAFOOD"], "Thailand", None), ("Tom yum", ["SEAFOOD"], "Thailand", None), ("Green curry", ["CHICKEN"], "Thailand", None),
    ("Pizza Margherita", ["VEG"], "Italy", None), ("Risotto", ["VEG"], "Italy", None), ("Paella", ["SEAFOOD"], "Spain", None),
    ("Falafel", ["VEG"], "Egypt", None), ("Hummus", ["VEG"], "Lebanon", None), ("Nasi lemak", ["CHICKEN"], "Malaysia", None),
    ("Hainanese chicken rice", ["CHICKEN"], "Singapore", None), ("Momo (food)", ["CHICKEN"], "Nepal", None),
]

def query(titles):
    q = {"action": "query", "format": "json", "formatversion": "2", "redirects": "1", "titles": "|".join(titles),
         "prop": "coordinates|pageimages|extracts|pageprops", "piprop": "name", "pilicense": "free",
         "exintro": "1", "explaintext": "1", "exsentences": "2", "exlimit": "max", "ppprop": "wikibase_item", "colimit": "max"}
    req = urllib.request.Request(API + "?" + urllib.parse.urlencode(q), headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                data = json.load(r)
            break
        except Exception as e:
            if attempt == 3: raise
            time.sleep(5 * (attempt + 1))
    qd = data.get("query", {})
    back = {}
    for k in ("normalized", "redirects"):
        for m in qd.get(k, []):
            back[m["to"]] = back.get(m["from"], m["from"])
    out = {}
    for p in qd.get("pages", []):
        if p.get("missing"): continue
        out[back.get(p["title"], p["title"])] = p
    return out

def fetch(titles):
    got = {}
    for i in range(0, len(titles), 20):
        got.update(query(titles[i:i + 20])); time.sleep(0.5)
    return got

def photo(page):
    f = page.get("pageimage")
    return "https://commons.wikimedia.org/wiki/Special:FilePath/" + urllib.parse.quote(f.replace("_", " ")) if f else None

def main(path):
    pack = json.load(gzip.open(path))
    by_id = {p["id"]: p for p in pack["places"]}
    pages = fetch([t for t, _, _ in PLACES])
    added = filled = 0
    for title, kind, country in PLACES:
        pg = pages.get(title)
        if not pg: print("not found:", title); continue
        qid = pg.get("pageprops", {}).get("wikibase_item"); co = (pg.get("coordinates") or [None])[0]
        if not qid or not co: print("no id or position:", title); continue
        text = (pg.get("extract") or "").strip()
        p = by_id.get(qid)
        if p:
            if len(p.get("summary", "")) < 60 and text: p["summary"] = text; filled += 1
            if not p.get("imageUrl") and photo(pg): p["imageUrl"] = photo(pg)
            p["popularity"] = max(p.get("popularity", 0), 0.8)
        else:
            p = {"id": qid, "name": pg["title"].split(",")[0].replace(" (food)", ""), "kind": kind, "country": country,
                 "region": None, "lat": co["lat"], "lon": co["lon"], "summary": text, "tags": [], "months": "111111111111",
                 "popularity": 0.8, "imageUrl": photo(pg), "attribution": "Wikidata (CC0); text from Wikipedia (CC BY-SA 4.0)"}
            pack["places"].append(p); by_id[qid] = p; added += 1
    dish_by_name = {d["name"].lower(): d for d in pack["dishes"]}
    dpages = fetch([t for t, _, _, _ in DISHES])
    dadded = 0
    for title, proteins, country, kind in DISHES:
        pg = dpages.get(title)
        if not pg: print("not found:", title); continue
        name = pg["title"].replace(" (food)", "").replace(" (dish)", "")
        qid = pg.get("pageprops", {}).get("wikibase_item") or name
        text = (pg.get("extract") or "").strip()
        d = next((x for x in pack["dishes"] if x["id"] == qid), None) or dish_by_name.get(name.lower())
        if d:
            if len(d.get("summary", "")) < 60 and text: d["summary"] = text
            if not d.get("imageUrl") and photo(pg): d["imageUrl"] = photo(pg)
            d["proteins"] = proteins; d["popularity"] = max(d.get("popularity", 0), 0.8)
        else:
            pack["dishes"].append({"id": qid, "name": name, "country": country, "proteins": proteins, "summary": text,
                                   "imageUrl": photo(pg), "popularity": 0.8,
                                   "attribution": "Wikidata (CC0); text from Wikipedia (CC BY-SA 4.0)", "kind": kind or "dish"})
            dadded += 1
    with gzip.open(path, "wt", encoding="utf-8") as out:
        json.dump(pack, out, ensure_ascii=False, separators=(",", ":"))
    print(f"Curated: {added} famous places added, {filled} descriptions filled, {dadded} dishes added")

if __name__ == "__main__":
    main(sys.argv[1])
