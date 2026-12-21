#!/usr/bin/env python3
"""Gives places and dishes a real description: the first sentences of their English
Wikipedia article, in place of a one-line stub. In place.

Usage: descriptions.py PACK.json.gz CACHE.json.gz [MINUTES]
The best-known items go first. Articles already fetched are kept in the cache file, so a
later run only asks Wikipedia about new items and re-applies the rest in seconds.
"""
import gzip, json, os, re, sys, time, urllib.parse, urllib.request

UA = "YatriRobot/0.1 (personal non-commercial app)"
CREDIT = "text from Wikipedia (CC BY-SA 4.0)"

def get(url, params):
    req = urllib.request.Request(url + "?" + urllib.parse.urlencode(params), headers={"User-Agent": UA, "Accept": "application/json"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except Exception as e:
            if attempt == 3: print("gave up:", e); return {}
            time.sleep(4 * (attempt + 1))

def titles_for(qids):
    out = {}
    for i in range(0, len(qids), 50):
        ents = get("https://www.wikidata.org/w/api.php", {"action": "wbgetentities", "format": "json", "ids": "|".join(qids[i:i + 50]),
                                                          "props": "sitelinks", "sitefilter": "enwiki"}).get("entities", {})
        for q, e in ents.items():
            t = e.get("sitelinks", {}).get("enwiki", {}).get("title")
            if t: out[q] = t
        time.sleep(0.2)
    return out

def extracts(titles):
    d = get("https://en.wikipedia.org/w/api.php", {"action": "query", "format": "json", "formatversion": "2", "redirects": "1",
            "prop": "extracts", "exintro": "1", "explaintext": "1", "exsentences": "3", "exlimit": "20", "titles": "|".join(titles)})
    qd = d.get("query", {}); back = {}
    for k in ("normalized", "redirects"):
        for m in qd.get(k, []): back[m["to"]] = back.get(m["from"], m["from"])
    return {back.get(p["title"], p["title"]): p.get("extract", "") for p in qd.get("pages", []) if not p.get("missing")}

def tidy(text):
    text = re.sub(r"\s*\([^()]*\)", "", text)          # pronunciations and native spellings
    text = re.sub(r"\s+", " ", text).strip()
    if len(text) > 420:
        cut = text[:420].rfind(". ")
        text = text[:cut + 1] if cut > 120 else text[:417].rsplit(" ", 1)[0] + "…"
    return text

def main(pack_path, cache_path, minutes=12):
    stop = time.time() + float(minutes) * 60
    pack = json.load(gzip.open(pack_path))
    cache = json.load(gzip.open(cache_path)) if os.path.exists(cache_path) else {}
    items = [x for x in pack["places"] + pack["dishes"] if re.match(r"^Q\d+$", x["id"])]
    todo = [x for x in sorted(items, key=lambda x: -x.get("popularity", 0)) if x["id"] not in cache and len(x.get("summary", "")) < 120]
    fetched = 0
    for i in range(0, len(todo), 200):
        if time.time() > stop: break
        chunk = todo[i:i + 200]
        names = titles_for([x["id"] for x in chunk])
        for q in (x["id"] for x in chunk):
            if q not in names: cache[q] = ""
        want = list(names.items())
        for j in range(0, len(want), 20):
            got = extracts([t for _, t in want[j:j + 20]])
            for q, t in want[j:j + 20]:
                cache[q] = tidy(got.get(t, "")); fetched += 1
            time.sleep(0.3)
    used = 0
    for x in items:
        text = cache.get(x["id"], "")
        if len(text) > max(80, len(x.get("summary", ""))) and len(x.get("summary", "")) < 120:
            x["summary"] = text; used += 1
            if CREDIT not in x.get("attribution", ""):
                x["attribution"] = (x.get("attribution", "") + "; " + CREDIT).strip("; ")
    with gzip.open(pack_path, "wt", encoding="utf-8") as f:
        json.dump(pack, f, ensure_ascii=False, separators=(",", ":"))
    with gzip.open(cache_path, "wt", encoding="utf-8") as f:
        json.dump(cache, f, ensure_ascii=False, separators=(",", ":"))
    stubs = sum(1 for x in pack["places"] if len(x.get("summary", "")) < 80)
    print(f"Descriptions: {fetched} articles read this run, {used} items described, {len(cache)} in cache, "
          f"{stubs} of {len(pack['places'])} places still short")

if __name__ == "__main__":
    main(*sys.argv[1:])
