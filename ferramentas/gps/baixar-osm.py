"""Baixa do OpenStreetMap (Overpass) o que gerar-lugares.py e gerar-avisos.py leem.

Uso: python ferramentas/gps/baixar-osm.py <pasta> <sul> <oeste> <norte> <leste>
Ex.:  python ferramentas/gps/baixar-osm.py dados-gps/osm -23.70 -46.75 -23.50 -46.55
As ruas vêm em quadros de 0,25 grau. O que já está na pasta não é pedido de novo: se o servidor recusar, espere e repita.
"""
import json, math, os, sys, time, urllib.error, urllib.parse, urllib.request

SERVIDOR = "https://overpass-api.de/api/interpreter"
CHAVES = ("amenity", "shop", "tourism", "historic", "leisure", "natural", "office", "healthcare", "man_made", "railway", "aeroway", "craft", "club", "sport", "building", "landuse", "place")
LADO = 0.25
# Os que cruzam a caixa e os que a contêm inteira: sem estes, uma caixa dentro da cidade ficaria sem o nome dela.
LIMITE = '["boundary"="administrative"]["admin_level"~"^(8|9|10)$"]["name"]'
pasta = sys.argv[1]
sul, oeste, norte, leste = map(float, sys.argv[2:6])
if not (sul < norte and oeste < leste):
    sys.exit("A ordem é: sul oeste norte leste")
os.makedirs(pasta, exist_ok=True)
caixa = f"({sul},{oeste},{norte},{leste})"


def pedir(nome, consulta):
    destino = os.path.join(pasta, nome)
    if os.path.exists(destino):
        return print(nome, "já existe")
    corpo = urllib.parse.urlencode({"data": "[out:json][timeout:180];" + consulta}).encode()
    for vez in range(4):
        try:
            pedido = urllib.request.Request(SERVIDOR, corpo, {"User-Agent": "painel-central/1.0"})
            with urllib.request.urlopen(pedido, timeout=200) as r:
                dados = r.read()
            if "remark" in json.loads(dados):
                raise RuntimeError("resposta incompleta: use uma área menor")
            break
        except urllib.error.HTTPError as e:
            if e.code not in (429, 504) or vez == 3:
                raise
            time.sleep(20 * (vez + 1))
    with open(destino, "wb") as f:
        f.write(dados)
    print(nome, len(dados) // 1024, "KB", flush=True)


pedir("lugares.json", "(" + "".join(f'nwr["name"]["{c}"]{caixa};' for c in CHAVES) + ");out center tags;")
pedir("limites.json", f"is_in({(sul + norte) / 2},{(oeste + leste) / 2})->.meio;(rel{LIMITE}{caixa};rel(pivot.meio){LIMITE};);out geom;")
pedir("avisos.json", f'(node["highway"="speed_camera"]{caixa};node["traffic_calming"]{caixa};);out;way(bn)["highway"];out geom;')
for i in range(math.ceil((norte - sul) / LADO - 1e-9)):
    for j in range(math.ceil((leste - oeste) / LADO - 1e-9)):
        a, b = sul + i * LADO, oeste + j * LADO
        quadro = f"({a:.4f},{b:.4f},{min(norte, a + LADO):.4f},{min(leste, b + LADO):.4f})"
        pedir(f"ruas-{i}-{j}.json", f'way{quadro}["highway"]["name"]["highway"!~"^(footway|path|steps|cycleway|track)$"];out geom;')
