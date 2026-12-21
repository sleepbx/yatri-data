#!/usr/bin/env python3
"""Gives places and dishes a real description: the first sentences of their English
Wikipedia article, in place of a one-line stub. In place.

Usage: descriptions.py PACK.json.gz CACHE.json.gz [MINUTES]
The best-known items go first. Articles already fetched are kept in the cache file, so a
later run only asks Wikipedia about new items and re-applies the rest in seconds.
"""
import gzip, json, os, re, sys, time, urllib.error, urllib.parse, urllib.request

UA = "YatriRobot/0.1 (personal non-commercial app)"
CREDIT = "text from Wikipedia (CC BY-SA 4.0)"

def get(url, params):
    """JSON from a Wikimedia API, or None when it keeps refusing (a slow-down answer waits as asked)."""
    req = urllib.request.Request(url + "?" + urllib.parse.urlencode(params), headers={"User-Agent": UA, "Accept": "application/json"})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code == 429 or e.code >= 500:
                wait = int(e.headers.get("Retry-After") or 0) or 10 * (attempt + 1)
                time.sleep(min(wait, 60)); continue
            print("refused:", e); return None
        except Exception as e:
            time.sleep(5 * (attempt + 1))
    print("gave up after retries"); return None

def titles_for(qids):
    """English article titles for Wikidata ids, from one query; None when the query failed."""
    values = " ".join("wd:" + q for q in qids)
    q = ("SELECT ?item ?t WHERE { VALUES ?item { " + values + " } ?a schema:about ?item; schema:isPartOf <https://en.wikipedia.org/>; "
         "schema:name ?t }")
    d = get("https://query.wikidata.org/sparql", {"query": q, "format": "json"})
    if d is None: return None
    return {b["item"]["value"].rsplit("/", 1)[-1]: b["t"]["value"] for b in d.get("results", {}).get("bindings", [])}

def extracts(titles):
    d = get("https://en.wikipedia.org/w/api.php", {"action": "query", "format": "json", "formatversion": "2", "redirects": "1",
            "prop": "extracts", "exintro": "1", "explaintext": "1", "exsentences": "3", "exlimit": "20", "titles": "|".join(titles)})
    if d is None: return None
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
    cache = {k: v for k, v in cache.items() if v}   # an empty answer may have been a refused request: ask again
    items = [x for x in pack["places"] + pack["dishes"] if re.match(r"^Q\d+$", x["id"])]
    todo = [x for x in sorted(items, key=lambda x: -x.get("popularity", 0)) if x["id"] not in cache and len(x.get("summary", "")) < 120]
    fetched = 0
    for i in range(0, len(todo), 200):
        if time.time() > stop: break
        chunk = todo[i:i + 200]
        names = titles_for([x["id"] for x in chunk])
        if names is None: time.sleep(30); continue
        for q in (x["id"] for x in chunk):
            if q not in names: cache[q] = ""
        want = list(names.items())
        for j in range(0, len(want), 20):
            if time.time() > stop: break
            got = extracts([t for _, t in want[j:j + 20]])
            if got is None: time.sleep(30); continue
            for q, t in want[j:j + 20]:
                if t in got: cache[q] = tidy(got[t]); fetched += 1
            time.sleep(1.0)
    used = 0
    for x in items:
        if x["id"] in cache and len(x.get("summary", "")) >= 120 and "(" in x["summary"][:80]:
            x["summary"] = tidy(x["summary"])     # pronunciations out of descriptions that are already long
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
