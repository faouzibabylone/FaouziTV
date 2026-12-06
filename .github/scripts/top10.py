#!/usr/bin/env python3
"""Top 10 FaouziTV : croise le Top 10 Netflix France (semaine), les tendances TMDB (semaine) et les titres
les plus populaires du moment sur Disney+, Prime Video et Canal+ en France (TMDB, ces plateformes ne publient
pas leur Top 10).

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
    lang = r.get("original_language") or ""
    if kind == "movie":
        return {"id": r["id"], "t": r.get("title") or "", "o": r.get("original_title") or "", "y": year(r.get("release_date")), "l": lang}
    return {"id": r["id"], "t": r.get("name") or "", "o": r.get("original_name") or "", "y": year(r.get("first_air_date")), "l": lang}


# Titres japonais, coréens, chinois… (dont les animes) : mis en avant seulement s'ils sont dans un Top France
ASIAN_LANGS = {"ja", "ko", "zh", "cn", "th", "vi", "id", "tl", "ms", "hi", "ta", "te", "ml", "kn", "bn"}


def asian(e):
    if e.get("l") in ASIAN_LANGS:
        return True
    # Titre original en kana, kanji, hangul ou thaï
    return any("\u3040" <= ch <= "\u9fff" or "\uac00" <= ch <= "\ud7af" or "\u0e00" <= ch <= "\u0e7f" for ch in e.get("o") or "")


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
        return {"id": None, "t": title, "o": title, "y": 0, "l": ""}
    low = title.strip().lower()
    name = "original_title" if kind == "movie" else "original_name"
    exact = [r for r in res if (r.get(name) or "").strip().lower() == low]
    # Titre identique d'abord, sinon le plus populaire parmi les 5 premiers (Netflix met surtout des titres récents)
    best = max(exact or res[:5], key=lambda r: r.get("popularity") or 0)
    return entry(best, kind)


PLATFORMS = ("Disney Plus", "Amazon Prime Video", "Canal+")


def providers(kind):
    """Identifiants TMDB des plateformes en France (cherchés par nom, ils peuvent changer)."""
    try:
        res = tmdb(f"watch/providers/{kind}", watch_region="FR").get("results", [])
    except Exception as e:
        print(f"::warning::Liste des plateformes indisponible ({e})")
        return {}
    return {r["provider_name"]: r["provider_id"] for r in res if r.get("provider_name") in PLATFORMS}


def platform_tops(kind):
    """10 titres les plus populaires du moment sur chaque plateforme (abonnement, France)."""
    tops = {}
    for name, pid in providers(kind).items():
        # Titres récents seulement (sinon Iron Man ou Titanic, toujours populaires, prennent toute la place) :
        # films sortis depuis 2 ans, séries avec un épisode diffusé depuis 3 mois
        since = time.strftime("%Y-%m-%d", time.gmtime(time.time() - (730 if kind == "movie" else 90) * 86400))
        recent = {"primary_release_date.gte": since} if kind == "movie" else {"air_date.gte": since}
        try:
            res = tmdb(f"discover/{kind}", watch_region="FR", with_watch_providers=pid,
                       with_watch_monetization_types="flatrate", sort_by="popularity.desc", **recent).get("results", [])
        except Exception as e:
            print(f"::warning::{name} indisponible ({e})"); continue
        tops[name] = [entry(r, kind) for r in res[:10]]
        print(f"{name} ({kind}) :", [e["t"] for e in tops[name]])
    return tops


def combine(netflix, trend, platforms):
    """Points : Netflix France (rang 1 → 20, rang 10 → 2), Disney+ / Prime / Canal+ (rang 1 → 6, rang 10 → 0,6),
    tendances TMDB (rang 1 → 10, rang 40 → 0,25). Un titre présent dans plusieurs classements additionne ses points."""
    scores, items = {}, {}
    def key(e):
        return e["id"] or ("t:" + e["t"].lower())
    def add(lst, pts):
        for i, e in enumerate(lst):
            k = key(e); items.setdefault(k, e); scores[k] = scores.get(k, 0) + pts(i)
    add(netflix, lambda i: (10 - i) * 2)
    for lst in platforms.values():
        add(lst, lambda i: (10 - i) * 0.6)
    add(trend, lambda i: (40 - i) / 4)
    # Titres asiatiques (dont animes) : gardés seulement s'ils sont dans un Top France
    # (Netflix France, Disney+ / Prime / Canal+ en France), pas s'ils viennent des seules tendances mondiales
    # Idem pour les autres langues : des seules tendances mondiales, on ne garde que le français et l'anglais
    france = {key(e) for lst in [netflix, *platforms.values()] for e in lst}
    def ok(k):
        e = items[k]
        return k in france or (not asian(e) and e.get("l", "") in ("fr", "en", ""))
    order = [k for k in sorted(scores, key=lambda k: -scores[k]) if ok(k)]
    return [{"t": items[k]["t"], "o": items[k]["o"], "y": items[k]["y"]} for k in order]


def main():
    if not TMDB:
        print("::notice::Secret TMDB_TOKEN absent : l'app garde son Top 10 calculé (récent + bien noté).")
        return
    nf = netflix_france()
    movies = combine([resolve(t, "movie") for t in nf["Films"]], trending("movie"), platform_tops("movie"))
    series = combine([resolve(t, "tv") for t in nf["TV"]], trending("tv"), platform_tops("tv"))
    if min(len(movies), len(series)) < 10:
        print(f"::error::Classement incomplet ({len(movies)} films, {len(series)} séries)"); sys.exit(1)
    os.makedirs("out", exist_ok=True)
    data = {"updated": int(time.time()), "source": "Netflix France + Disney+ / Prime Video / Canal+ + tendances TMDB", "movies": movies, "series": series}
    with open("out/top10.json", "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False)
    print("Films :", [m["t"] for m in movies[:10]])
    print("Séries :", [s["t"] for s in series[:10]])


if __name__ == "__main__":
    main()
