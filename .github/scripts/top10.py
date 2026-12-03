#!/usr/bin/env python3
"""Top 10 FaouziTV : croise le Top 10 Netflix France (semaine) avec les tendances TMDB (semaine).

Sortie : out/top10.json = {updated, source, movies: [{t, o, y}], series: [...]}, du plus au moins populaire.
Un titre présent dans les deux classements monte. Titres en français grâce à TMDB.
La clé TMDB vient de la variable d'environnement TMDB (secret GitHub), jamais du code.
"""
import csv, io, json, os, sys, time, urllib.parse, urllib.request

TMDB = os.environ.get("TMDB", "").strip()
NETFLIX_TSV = "https://www.netflix.com/tudum/top10/data/all-weeks-countries.tsv"


def get(url, headers=None):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0", "Accept": "application/json", **(headers or {})})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return r.read()
        except Exception as e:
            if attempt == 2:
                raise
            time.sleep(3)


def tmdb(path, **params):
    params["language"] = "fr-FR"
    headers = {}
    if len(TMDB) > 40:
        headers["Authorization"] = "Bearer " + TMDB
    else:
        params["api_key"] = TMDB
    return json.loads(get("https://api.themoviedb.org/3/" + path + "?" + urllib.parse.urlencode(params), headers))


def year(d):
    try:
        return int((d or "")[:4])
    except ValueError:
        return 0


def entry(r, kind):
    if kind == "movie":
        return {"id": r["id"], "t": r.get("title") or "", "o": r.get("original_title") or "", "y": year(r.get("release_date"))}
    return {"id": r["id"], "t": r.get("name") or "", "o": r.get("original_name") or "", "y": year(r.get("first_air_date"))}


def trending(kind):
    out = []
    for page in (1, 2):
        out += [entry(r, kind) for r in tmdb(f"trending/{kind}/week", page=page).get("results", [])]
    return out


def netflix_france():
    """Dernière semaine du Top 10 Netflix France : {"Films": [titres], "TV": [titres]} dans l'ordre."""
    try:
        text = get(NETFLIX_TSV).decode("utf-8")
    except Exception as e:
        print(f"::warning::Top 10 Netflix indisponible ({e}) : tendances TMDB seules")
        return {"Films": [], "TV": []}
    rows = [r for r in csv.DictReader(io.StringIO(text), delimiter="\t") if r.get("country_iso2") == "FR"]
    if not rows:
        return {"Films": [], "TV": []}
    week = max(r["week"] for r in rows)
    res = {}
    for cat in ("Films", "TV"):
        sel = sorted((r for r in rows if r["week"] == week and r["category"] == cat), key=lambda r: int(r["weekly_rank"]))
        seen, titles = set(), []
        for r in sel:
            if r["show_title"] not in seen:
                seen.add(r["show_title"]); titles.append(r["show_title"])
        res[cat] = titles
    print(f"Netflix France, semaine du {week} : {len(res['Films'])} films, {len(res['TV'])} séries")
    return res


def resolve(title, kind):
    """Titre Netflix (anglais) → titre français, original et année via la recherche TMDB."""
    try:
        res = tmdb(f"search/{kind}", query=title).get("results", [])
    except Exception:
        res = []
    if not res:
        return {"id": None, "t": title, "o": title, "y": 0}
    low = title.strip().lower()
    name = "original_title" if kind == "movie" else "original_name"
    exact = [r for r in res if (r.get(name) or "").strip().lower() == low]
    # Titre identique d'abord, sinon le plus populaire parmi les 5 premiers (Netflix met surtout des titres récents)
    best = max(exact or res[:5], key=lambda r: r.get("popularity") or 0)
    return entry(best, kind)


def combine(netflix, trend):
    """Score : Netflix France (rang 1 → 20 pts, rang 10 → 2 pts) + tendances (rang 1 → 10 pts, rang 40 → 0,25 pt)."""
    scores, items = {}, {}
    def key(e):
        return e["id"] or ("t:" + e["t"].lower())
    for i, e in enumerate(netflix):
        k = key(e); items.setdefault(k, e); scores[k] = scores.get(k, 0) + (10 - i) * 2
    for i, e in enumerate(trend):
        k = key(e); items.setdefault(k, e); scores[k] = scores.get(k, 0) + (40 - i) / 4
    order = sorted(scores, key=lambda k: -scores[k])
    return [{"t": items[k]["t"], "o": items[k]["o"], "y": items[k]["y"]} for k in order]


def main():
    if not TMDB:
        print("::notice::Secret TMDB_TOKEN absent : l'app garde son Top 10 calculé (récent + bien noté).")
        return
    nf = netflix_france()
    movies = combine([resolve(t, "movie") for t in nf["Films"]], trending("movie"))
    series = combine([resolve(t, "tv") for t in nf["TV"]], trending("tv"))
    if min(len(movies), len(series)) < 10:
        print(f"::error::Classement incomplet ({len(movies)} films, {len(series)} séries)"); sys.exit(1)
    os.makedirs("out", exist_ok=True)
    data = {"updated": int(time.time()), "source": "Netflix France + tendances TMDB", "movies": movies, "series": series}
    with open("out/top10.json", "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
    print("Films :", [m["t"] for m in movies[:10]])
    print("Séries :", [s["t"] for s in series[:10]])


if __name__ == "__main__":
    main()
