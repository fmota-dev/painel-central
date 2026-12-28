"""Monta app/src/main/assets/lugares.tsv com os lugares que têm nome no OpenStreetMap (ODbL): nome, rua e bairro, latitude, longitude, cidade.

Uso: python ferramentas/gps/gerar-lugares.py <pasta> [cidade]
A pasta é a de baixar-osm.py. O nome da cidade dada (a sua) não aparece no detalhe dos lugares dela que têm bairro.
"""
import collections, glob, json, math, os, re, sys

CHAVES = ("amenity", "shop", "tourism", "historic", "leisure", "natural", "office", "healthcare", "man_made", "railway", "aeroway", "craft", "club", "sport", "building", "landuse", "place")
FORA = {("building", "house"), ("building", "detached"), ("place", "municipality"), ("place", "farm"), ("railway", "rail"), ("railway", "abandoned"), ("railway", "disused")}
LADO, PERTO_M = 0.003, 200
# Casa de gente, e não comércio: o OpenStreetMap tem algumas, e elas não entram no app.
CASA = re.compile(r"(antiga )?casa d(?!o estudante)|minha casa|resid[eê]ncia d|ch[aá]cara d|piscina da casa", re.I)
MORADIA = {("tourism", "chalet"), ("tourism", "guest_house"), ("leisure", "swimming_pool"), ("place", "isolated_dwelling")}
# Nomes de casas de pessoas que a regra acima não pega: confira a lista "fora" e o arquivo gerado, e acrescente aqui.
PARTICULARES = set()
LIXO = re.compile(r"unnamed road|rua tal ", re.I)
pasta = sys.argv[1]
cidade_da_pessoa = sys.argv[2] if len(sys.argv) > 2 else None


def ler(nome):
    with open(nome, encoding="utf-8") as f:
        return json.load(f)["elements"]


def metros(lat, lon, a, b):
    """Do ponto ao trecho a-b."""
    k = 111320 * math.cos(math.radians(lat))
    ax, ay, bx, by = (a["lon"] - lon) * k, (a["lat"] - lat) * 110574, (b["lon"] - lon) * k, (b["lat"] - lat) * 110574
    dx, dy = bx - ax, by - ay
    t = max(0, min(1, -(ax * dx + ay * dy) / (dx * dx + dy * dy))) if dx or dy else 0
    return math.hypot(ax + t * dx, ay + t * dy)


quadros = collections.defaultdict(list)
for arquivo in glob.glob(os.path.join(pasta, "ruas-*.json")):
    for via in ler(arquivo):
        for a, b in zip(via["geometry"], via["geometry"][1:]):
            for x in range(int(min(a["lat"], b["lat"]) // LADO), int(max(a["lat"], b["lat"]) // LADO) + 1):
                for y in range(int(min(a["lon"], b["lon"]) // LADO), int(max(a["lon"], b["lon"]) // LADO) + 1):
                    quadros[x, y].append((via["tags"]["name"], a, b))


def rua(lat, lon):
    x, y = int(lat // LADO), int(lon // LADO)
    perto = [(metros(lat, lon, a, b), n) for i in (-1, 0, 1) for j in (-1, 0, 1) for n, a, b in quadros[x + i, y + j]]
    achada = min(perto, default=(PERTO_M, None))
    return achada[1] if achada[0] < PERTO_M else None


limites = []
for r in ler(os.path.join(pasta, "limites.json")):
    trechos = [(p, q) for m in r["members"] if m["type"] == "way" and "geometry" in m for p, q in zip(m["geometry"], m["geometry"][1:])]
    if trechos:
        lats, lons = [p["lat"] for t in trechos for p in t], [p["lon"] for t in trechos for p in t]
        limites.append((int(r["tags"]["admin_level"]), r["tags"]["name"], trechos, min(lats), max(lats), min(lons), max(lons)))


def dentro(nivel, lat, lon):
    for n, nome, trechos, a, b, c, d in limites:
        if n == nivel and a <= lat <= b and c <= lon <= d:
            if sum((p["lat"] > lat) != (q["lat"] > lat) and lon < (q["lon"] - p["lon"]) * (lat - p["lat"]) / (q["lat"] - p["lat"]) + p["lon"] for p, q in trechos) % 2:
                return nome


def limpo(t):
    return " ".join((t or "").split())


linhas, fora = set(), []
for e in ler(os.path.join(pasta, "lugares.json")):
    t = e["tags"]
    especies = [(k, t[k]) for k in CHAVES if k in t]
    if not especies or all(x in FORA for x in especies):
        continue
    nome = limpo(t["name"])
    usos = [x for x in especies if x[0] != "building"]
    if len(nome) <= 2 and not {"shop", "amenity"} & set(t) or LIXO.match(nome) or nome in PARTICULARES or CASA.match(nome) and usos and all(x in MORADIA for x in usos):
        fora.append(nome)
        continue
    onde = e.get("center") or e
    lat, lon = onde["lat"], onde["lon"]
    via = None if "place" in t and t["place"] != "square" else limpo(t.get("addr:street")) or rua(lat, lon)
    numero = limpo(t.get("addr:housenumber"))
    if via and numero and t.get("addr:street"):
        via += ", " + numero
    bairro, cidade = dentro(10, lat, lon), dentro(8, lat, lon)
    partes = [via, bairro, cidade if cidade != cidade_da_pessoa or not bairro else None]
    detalhe = " · ".join(p for i, p in enumerate(partes) if p and p not in partes[:i])
    linhas.add((nome, detalhe, f"{lat:.5f}", f"{lon:.5f}", cidade or ""))
destino = os.path.join(os.path.dirname(__file__), "../../app/src/main/assets/lugares.tsv")
with open(destino, "w", encoding="utf-8", newline="\n") as f:
    f.writelines("\t".join(l) + "\n" for l in sorted(linhas))
print("fora:", sorted(fora))
print(len(linhas), "lugares,", os.path.getsize(destino) // 1024, "KB")
