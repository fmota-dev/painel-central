"""Radares fixos e lombadas do OpenStreetMap para o GPS: uma linha por ponto, com tipo (R ou L), latitude, longitude, limite do radar
e os rumos em que se passa por ele (nenhum: não se sabe em que rua está).
Uso: python gerar-avisos.py <pasta de baixar-osm.py>/avisos.json   (grava app/src/main/assets/avisos.tsv)"""
import collections, json, math, pathlib, re, sys

LOMBADAS = {"hump", "bump", "table", "yes", "mini_bumps", "cushion"}
A_PE = {"footway", "path", "cycleway", "steps", "pedestrian", "corridor"}
SO_ONIBUS = {"busway", "construction"}
tudo = json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8"))["elements"]


def rumo(a, b):
    x = (b["lon"] - a["lon"]) * math.cos(math.radians(a["lat"]))
    return round(math.degrees(math.atan2(x, b["lat"] - a["lat"]))) % 360


def metros(a, b):
    return math.hypot((a[1] - b[1]) * math.cos(math.radians(a[0])), a[0] - b[0]) * 111_320


rumos, na_via = collections.defaultdict(set), set()
marca = {n["id"]: n["tags"].get("direction", "").lower() for n in tudo if n["type"] == "node"}
for w in tudo:
    if w["type"] != "way" or w["tags"]["highway"] in A_PE | SO_ONIBUS: continue
    pontos, mao = w["geometry"], w["tags"].get("oneway", "yes" if w["tags"].get("junction") == "roundabout" else "no")
    for i, n in enumerate(w["nodes"]):
        na_via.add(n)
        # De um ponto antes a um depois: na esquina da linha, vale a média das duas direções.
        r = rumo(pontos[max(0, i - 1)], pontos[min(len(pontos) - 1, i + 1)])
        # O radar que diz em que sentido vale; em graus não se usa, porque uns marcam para onde ele olha e outros, o da via.
        if mao not in ("yes", "-1") and marca.get(n) in ("forward", "backward"):
            rumos[n].add(r if marca[n] == "forward" else (r + 180) % 360)
            continue
        rumos[n] |= {r} if mao == "yes" else {(r + 180) % 360} if mao == "-1" else {r, (r + 180) % 360}

de_onibus = {n for w in tudo if w["type"] == "way" and w["tags"]["highway"] in SO_ONIBUS for n in w["nodes"]} - na_via

linhas = []
for n in tudo:
    if n["type"] != "node" or n["id"] in de_onibus: continue
    t = n["tags"]
    radar = t.get("highway") == "speed_camera"
    if not radar and (t.get("traffic_calming") not in LOMBADAS or n["id"] not in na_via): continue
    limite = re.fullmatch(r"\d+", t.get("maxspeed", "")) if radar else None
    aqui = (n["lat"], n["lon"], sorted(rumos[n["id"]]))
    # Um radar por faixa da mesma pista é um radar só.
    if radar and any(l[0] == "R" and l[2] == aqui[2] and metros(l[1], aqui) < 30 for l in linhas): continue
    linhas.append(("R" if radar else "L", aqui[:2], aqui[2], limite.group() if limite else ""))
linhas.sort()
saida = pathlib.Path(__file__).parents[2] / "app/src/main/assets/avisos.tsv"
saida.write_text("".join(f"{t}\t{p[0]:.6f}\t{p[1]:.6f}\t{l}\t{','.join(map(str, r))}\n" for t, p, r, l in linhas), encoding="utf-8", newline="\n")
print(collections.Counter(l[0] for l in linhas), "radares sem rua:", sum(l[0] == "R" and not l[2] for l in linhas), saida.stat().st_size // 1024, "KB")
