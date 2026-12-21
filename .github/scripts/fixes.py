#!/usr/bin/env python3
"""Corrects known data problems in a pack, in place.

Usage: fixes.py PACK.json.gz
- A dish whose name or description names fish or seafood is never marked veg.
- Places in Antarctica are dropped (glaciers nobody can visit).
- Chocolates and sweets: one entry per name and one per photo, the best-known kept.
- Islands are nature, not beaches, unless their name says beach or coast.
- Dams rank far below real sights, so a state's top places are what people visit.
- The same place twice (same name, under 3 km apart) is kept once, the better-known one.
- Packaged chocolates: no photo, drinks and baking items dropped; brand in the name; one per
  brand and product line (sizes and spelling slips merged); the full-size pack photo.
- Hidden gems: per country, places with a photo and a real description that rank just below
  the famous ones, never military sites, bunkers, prisons, mines or plants.
"""
import math
import gzip, json, re, sys

SEA = re.compile(r"\b(eel|unagi|unadon|sardines?|sarde|fish|prawns?|shrimps?|crabs?|lobsters?|squid|octopus|tuna|salmon|anchov(y|ies)|clams?|mussels?|oysters?|cod|mackerel|sashimi|seafood|kingfish|pomfret|hilsa)\b", re.I)
CHICKEN = re.compile(r"\bchicken\b", re.I)
MUTTON = re.compile(r"\b(mutton|lamb|goat)\b", re.I)

BRANDS = {"dairy milk": "Cadbury", "cadbury dairy milk": "Cadbury", "cadbury bournville": "Cadbury", "5star": "Cadbury",
          "kitkat": "Nestlé", "nestle": "Nestlé", "didier and frank": "Didier & Frank", "hershey's": "Hershey's",
          "mondelez international": "Cadbury", "mondelez": "Cadbury", "cadbary": "Cadbury", "kinder": "Ferrero", "snickers": "Mars"}
MAKER = {"Hershey's": "United States", "Godiva": "Belgium", "Ferrero": "Italy", "Lindt": "Switzerland", "Ritter Sport": "Germany",
         "Toblerone": "Switzerland", "Mars": "United States", "Galaxy": "United Kingdom", "Lotte": "South Korea"}
STOP = {"dairy", "milk", "classic", "chocolate", "chocolates", "choco", "the", "and", "bar", "gadour", "family", "pack", "minis",
        "mini", "tiny", "treats", "coated", "smooth", "silky", "shares", "hershys", "with", "of", "intense", "cacao", "cocoa"}
CHOCOLATE = re.compile(r"chocolat|choco|cocoa|cacao|kit ?kat|5 ?star|dairy milk|diary milk|milkybar|bournville|kinder|toblerone|"
                       r"snickers|bounty|munch|perk\b|fuse\b|kisses|truffle|praline|ferrero|lindt|ritter|galaxy|twix|mars\b", re.I)
NAME_BRANDS = [(r"dairy milk|bournville|5 ?star|cadbury|perk\b|fuse\b|silk\b", "Cadbury"), (r"\bamul\b", "Amul"), (r"galaxy", "Galaxy"),
               (r"kit ?kat|milkybar|munch|nestl", "Nestlé"), (r"hershey", "Hershey's"), (r"kinder|ferrero", "Ferrero"),
               (r"lindt", "Lindt"), (r"ritter", "Ritter Sport"), (r"toblerone", "Toblerone"), (r"snickers", "Mars")]
NOT_A_BAR = re.compile(r"tic ?tac|toffee|candy|cookie|cake|\bpie\b|chocobakes|fills\b|rolls\b|tubes\b|milk ?shake|chocolate milk$|\bmilk drink|compound|\bchips\b|\bpowder\b|\bsyrup\b|\bspread\b", re.I)
FILLER = re.compile(r"\b(\d+(\.\d+)?\s*(g|gm|gms|gram|grams|kg|oz|ml)\b|pack|bar|bars|chocolates?|choco|classic|the|with|and|of|-|\(|\))", re.I)

def chocolates(dishes):
    out, seen, dropped, per_brand = [], set(), 0, {}
    for d in sorted(dishes, key=lambda x: -x.get("popularity", 0)):
        if d.get("kind") == "sweet" and re.search(r"chocolate milk|milk ?shake", d["name"], re.I):
            dropped += 1; continue
        if not d["id"].startswith("off:"):
            if d.get("kind") == "sweet":
                m0 = re.match(r"By ([^.]+)\.", d.get("summary", ""))
                b0 = (m0.group(1) if m0 else d["name"].split()[0]).lower()
                if per_brand.get("wd:" + b0, 0) >= 3: dropped += 1; continue
                per_brand["wd:" + b0] = per_brand.get("wd:" + b0, 0) + 1
            out.append(d); continue
        if not d.get("imageUrl") or NOT_A_BAR.search(d["name"]) or not CHOCOLATE.search(d["name"] + " " + d.get("summary", "")):
            dropped += 1; continue
        m = re.match(r"By ([^.]+)\.", d.get("summary", ""))
        brand = m.group(1).strip() if m else ""
        if len(brand) > 22: brand = brand.split()[0]
        if brand.isupper() and len(brand) > 3: brand = ""
        brand = BRANDS.get(brand.lower(), brand)
        if not brand:
            brand = next((b for k, b in NAME_BRANDS if re.search(k, d["name"], re.I)), "")
        name = re.sub(r"\s+", " ", d["name"].replace("Diary", "Dairy").replace("diary", "dairy"))
        name = re.sub(r"[,(]?\s*\d+(\.\d+)?\s*(g|gm|gms|grams?|kg|oz)\b\)?", "", name, flags=re.I).strip(" ,-")
        if len(name) > 42: name = name[:42].rsplit(" ", 1)[0]
        if name == name.lower(): name = name.title()
        name = " ".join(w.capitalize() if w.isupper() and len(w) > 3 else w for w in name.split())
        if brand and brand.lower().split()[0] not in name.lower():
            name = brand + " " + name
        line = FILLER.sub(" ", name.lower())
        for w in (brand.lower().split() + ["cadbury", "amul", "galaxy", "nestle", "nestlé", "kitkat"]):
            line = re.sub(r"\b" + re.escape(w) + r"\b", " ", line)
        words = set(re.findall(r"[a-z]+", line.replace("&", " ").replace("5 star", "5star").replace("5star", "fivestar"))) - STOP
        if not brand or per_brand.get(brand, 0) >= 4:
            dropped += 1; continue
        key = (brand.lower(), " ".join(sorted(words)) or "plain")
        if key in seen:
            dropped += 1; continue
        seen.add(key); per_brand[brand] = per_brand.get(brand, 0) + 1
        d["country"] = next((c for b, c in MAKER.items() if brand.startswith(b)), d.get("country"))
        d["name"] = name
        d["imageUrl"] = re.sub(r"\.(100|200|400)\.jpg$", ".full.jpg", d["imageUrl"])
        out.append(d)
    return out, dropped

NOT_GEM = re.compile(r"bunker|military|barracks|air ?base|airfield|airport|prison|jail|cemetery|graveyard|mine\b|quarry|"
                     r"power (station|plant)|dam\b|reservoir|weir|landfill|sewage|factory|warehouse|substation|radar|missile", re.I)

def hidden_gems(places):
    by_country = {}
    for p in places:
        tags = p.setdefault("tags", [])
        if "gem" in tags: tags.remove("gem")
        text = p["name"] + " " + p.get("summary", "")
        if (p.get("imageUrl") and len(p.get("summary", "")) >= 40 and p["kind"] != "CITY" and not NOT_GEM.search(text)
                and not ({"dam", "unesco", "top", "unsafe"} & set(tags)) and p.get("popularity", 0) < 0.15
                and not re.search(r"\b(island|islet|atoll)\b", p["name"], re.I)):
            by_country.setdefault(p.get("country") or "", []).append(p)
    n = 0
    for ps in by_country.values():
        if len(ps) < 8: continue
        ps.sort(key=lambda x: -x.get("popularity", 0))
        lo, hi = max(1, int(len(ps) * 0.08)), max(2, int(len(ps) * 0.35))
        for p in ps[lo:hi]:
            p["tags"].append("gem"); n += 1
    return n

OFF_WORLD = re.compile(r"\bon (Mars|the Moon|Mercury|Venus|Io|Europa|Titan|Callisto|Ganymede|Pluto|Ceres|Vesta)\b|\b(lunar|martian) |"
                       r"^(crater|vallis|mons|montes|planitia|rupes|dorsum|chasma|fossa|patera|mare|lacus|sinus)\b", re.I)
MAP_PHOTO = re.compile(r"(map|locator|location|satellite|relief|topograph|orthographic|landsat|modis|sentinel|karte|_lage|lage_|"
                       r"\bISS0\d|globe|terrain|\bLocMap|positionskarte|floor ?plan|grundriss|_plan[_.]|\bplan\b|layout|diagram|schema|\.svg$)", re.I)
OLD_COUNTRY = {"United States of America": "United States", "realm of the United Kingdom": "United Kingdom",
               "Kingdom of the Netherlands": "Netherlands", "Republic of Ireland": "Ireland", "Kingdom of Denmark": "Denmark",
               "People's Republic of China": "China", "Czechia": "Czech Republic", "British Raj": "India", "Dominion of India": "India", "Company rule in India": "India", "Mughal Empire": "India",
               "Soviet Union": "Russia", "Russian Empire": "Russia", "Empire of Japan": "Japan", "Ottoman Empire": "Turkey",
               "Kingdom of Italy": "Italy", "Qing dynasty": "China", "Republic of China (1912–1949)": "China",
               "Kingdom of Great Britain": "United Kingdom", "Kingdom of England": "United Kingdom", "Kingdom of Scotland": "United Kingdom",
               "West Germany": "Germany", "East Germany": "Germany", "Weimar Republic": "Germany", "German Empire": "Germany",
               "Austria-Hungary": "Austria", "Czechoslovakia": "Czech Republic", "Yugoslavia": "Serbia", "Persia": "Iran",
               "Ceylon": "Sri Lanka", "Burma": "Myanmar", "Siam": "Thailand", "Kingdom of France": "France", "Al-Andalus": "Spain"}
DASHI = re.compile(r"\b(udon|soba|miso|dashi|katsuobushi|bonito|zushi|sushi|oden|nabe)\b", re.I)
PORK = re.compile(r"\b(pork|bacon|ham|lard|pig|chashu|tonkotsu|prosciutto|salami|chorizo|beef|veal|sausages?|gelatine?|goose|duck|turkey|rabbit|venison|horse)\b|"
                  r"lasagn|consomm|sour rye soup|bolognese|amatrician|b[áa]nh ch[ưu]ng|\bramen\b|carbonara|\bph[ởo]\b|quattro stagioni|\bbuffalo|carabao|soto kudus|karn[ıi]yar[ıi]k|h[üu]nk[âa]r ?be[ğg]endi", re.I)
GELATIN = re.compile(r"s'?mores?\b|haribo|gumm(y|ies|i)|jelly bean|marshmallow|tagada|gelatin|jelly baby|wine gum|airheads?\b.*(gum|chew)", re.I)
NOT_SWEET = re.compile(r"\b(cola|soft drink|beverage|soda|energy drink)\b|^(cocoa|cocoa bean|cocoa powder|chocolate liquor|raw chocolate|organic chocolate|chocolate)$", re.I)
EGGPLANT = re.compile(r"eggplant|aubergine|brinjal|baigan|baingan|begun", re.I)
HOTEL = re.compile(r"\b(hotel|hyatt|hilton|marriott|sheraton|novotel|ibis|radisson|ritz-carlton|four seasons|holiday inn|"
                   r"intercontinental|westin|accor|motel|hostel)\b", re.I)
OFF_LIMITS = re.compile(r"^(North Sentinel Island|South Sentinel Island|Niʻihau|Niihau|Barren Island|Car Nicobar|Sentinel Island)$", re.I)
WAR_REGION = re.compile(r"donet|luhans|zaporizh|kherson|gaza|crimea|sevastopol", re.I)
UNSAFE_COUNTRY = {"Syria", "Yemen", "Afghanistan", "Somalia", "South Sudan", "Sudan", "Libya", "Mali", "Burkina Faso", "Niger",
                  "Central African Republic", "Haiti", "Iraq"}
DESSERT = re.compile(r"\b(pancake|dessert|pudding|cake|sweet|pastry|cookie|biscuit|bread)\b", re.I)
GENERIC_PARENS = re.compile(r"\s*\((place|town|city|village|temple|hill|mountain|lake|river|beach|island|fort|site|india|kerala|tamil nadu)\)$", re.I)
ADMIN = re.compile(r"^(prefecture|province|district|state|region|county|governorate|oblast|canton)\b|\b(prefecture|province|district) of\b", re.I)
MUSEUM = re.compile(r"\b(museum|gallery|galerie|museo|musée|museu|museet|muzeum|kunsthalle)\b", re.I)
MARKET = re.compile(r"\b(market|bazaar|bazar|souk|marché|haat)\b", re.I)
ZOO = re.compile(r"\b(zoo|zoological (park|garden)|aquarium|safari park)\b", re.I)
RANGE = re.compile(r"\bmountain (range|chain)\b|^range\b|\bghats\b", re.I)

def main(path):
    pack = json.load(gzip.open(path))
    off_world = len(pack["places"])
    pack["places"] = [p for p in pack["places"] if -90 <= p["lat"] <= 90 and -180 <= p["lon"] <= 180
                      and not (p["lat"] == 0 and p["lon"] == 0) and not OFF_WORLD.search(p.get("summary", ""))
                      and not re.match(r"cultural heritage [A-Z]-[\d-]+", p["name"], re.I)
                      and not OFF_LIMITS.match(p["name"])
                      and not (HOTEL.search(p["name"]) and "top" not in p.get("tags", [])) and not (p.get("country") == "Ukraine" and WAR_REGION.search(p.get("region") or ""))
                      and not (p.get("country") in ("Palestine", "State of Palestine") and WAR_REGION.search(p.get("region") or p["name"]))]
    off_world -= len(pack["places"])
    maps = kinds = 0
    for p in pack["places"]:
        tags = p.setdefault("tags", [])
        if "top" not in tags: p["popularity"] = min(p.get("popularity", 0), 0.96)   # only the curated best-known sights rank above
        if p.get("country") in UNSAFE_COUNTRY and "unsafe" not in tags:
            tags.append("unsafe"); p["popularity"] = round(p.get("popularity", 0) * 0.3, 4)
        p["country"] = OLD_COUNTRY.get(p.get("country"), p.get("country"))
        p["name"] = GENERIC_PARENS.sub("", p["name"])
        if p.get("imageUrl") and MAP_PHOTO.search(p["imageUrl"].rsplit("/", 1)[-1]):
            p["imageUrl"] = None; maps += 1
        summ = p.get("summary", "")
        lead = summ[:50]
        if p["kind"] in ("MONUMENT", "OTHER", "CITY", "PARK", "FORT") and p["kind"] not in ("MUSEUM", "MARKET", "ZOO"):
            if ZOO.search(p["name"]) or re.match(r"(zoo|aquarium)\b", lead, re.I): p["kind"] = "ZOO"; kinds += 1; continue
            if p["kind"] != "CITY" and (MUSEUM.search(p["name"]) or re.match(r"(art |history |national |military |science )?(museum|gallery)\b", lead, re.I)):
                p["kind"] = "MUSEUM"; kinds += 1; continue
            if p["kind"] not in ("CITY", "PARK") and (MARKET.search(p["name"]) or re.match(r"(street |night |flea |covered )?(market|bazaar|souk)\b", lead, re.I)):
                p["kind"] = "MARKET"; kinds += 1; continue
        if p["kind"] in ("MONUMENT", "FORT", "TEMPLE"):
            if RANGE.search(summ[:80]) or RANGE.search(p["name"]): p["kind"] = "HILL"; kinds += 1
            elif ADMIN.search(summ[:60]) or re.search(r"\b(Prefecture|Province|District|Oblast|Governorate)$", p["name"]): p["kind"] = "CITY"; kinds += 1
    for d in pack["dishes"]:
        d["country"] = OLD_COUNTRY.get(d.get("country"), d.get("country"))
        text = d["name"] + " " + d.get("summary", "")
        prot = d.get("proteins") or []
        if d.get("country") == "Japan" and prot in ([], ["VEG"]) and DASHI.search(text):
            d["proteins"] = ["SEAFOOD"]
        if "CHICKEN" in prot and DESSERT.search(text) and not re.search(r"\bchicken\b", text, re.I):
            d["proteins"] = [x for x in prot if x != "CHICKEN"] or ["VEG"]
    before_pork = len(pack["dishes"])
    for d in pack["dishes"]:
        text = d["name"] + " " + d.get("summary", "")
        if "EGG" in (d.get("proteins") or []) and EGGPLANT.search(text) and not re.search(r"\beggs?\b", text, re.I):
            d["proteins"] = [x for x in d["proteins"] if x != "EGG"] or ["VEG"]
        if re.search(r"tamago|omelet|omelette", d["name"], re.I) and d.get("proteins") in ([], ["VEG"]):
            d["proteins"] = ["EGG"]
    # A dish marked veg whose description says meat is unknown meat: left out rather than shown as veg.
    pack["dishes"] = [d for d in pack["dishes"] if not (d.get("proteins") in ([], ["VEG"]) and re.search(r"\b(meat|minced|mince|ground lamb|ground beef)\b", d.get("summary", ""), re.I))]
    pack["dishes"] = [d for d in pack["dishes"] if not PORK.search(d["name"] + " " + d.get("summary", "")[:220])]
    pack["dishes"] = [d for d in pack["dishes"] if d.get("kind") != "sweet" or (d.get("imageUrl") and not GELATIN.search(d["name"] + " " + d.get("summary", ""))
                      and not NOT_SWEET.search(d["name"]) and not NOT_SWEET.search(d.get("summary", "")[:60]))]
    pork = before_pork - len(pack["dishes"])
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
    photo_used = set()   # one photo shows one place: the best-known keeps it
    for p in sorted(pack["places"], key=lambda x: -x.get("popularity", 0)):
        if p.get("imageUrl"):
            if p["imageUrl"] in photo_used: p["imageUrl"] = None
            else: photo_used.add(p["imageUrl"])
    pack["dishes"], choc = chocolates(pack["dishes"])
    gems = hidden_gems(pack["places"])
    print(f"Fixes: {off_world} places off Earth, with impossible positions or only a heritage-register number dropped, {maps} map pictures removed, "
          f"{kinds} museums, markets, zoos, areas and ranges retyped, {pork} pork or beef dishes dropped")
    with gzip.open(path, "wt", encoding="utf-8") as out:
        json.dump(pack, out, ensure_ascii=False, separators=(",", ":"))
    print(f"Fixes: {fixed} dish tags corrected, {dupes} repeated sweets dropped, {before - len(pack['places']) - merged} Antarctic places dropped, "
          f"{islands} islands moved from beaches to nature, {dams} dams ranked lower, {merged} repeated places merged, "
          f"{choc} packaged chocolates dropped as repeats or without a photo, {gems} hidden gems marked")

if __name__ == "__main__":
    main(sys.argv[1])
