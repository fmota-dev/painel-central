"""Separa, dos blocos que o Valhalla gerou, os que tocam a sua região, para o arquivo caber no celular.

Uso, na pasta que tem tiles/ e valhalla.json:  python recortar-rotas.py <sul> <oeste> <norte> <leste>
Deixa os blocos em tiles_regiao/ e a configuração em valhalla_regiao.json.
"""
import json, os, shutil, sys

S, W, N, E = map(float, sys.argv[1:5])
GRAUS = {0: 4.0, 1: 1.0, 2: 0.25}
total = quantos = 0
shutil.rmtree("tiles_regiao", ignore_errors=True)
for d, _, arquivos in os.walk("tiles"):
    for f in arquivos:
        if not f.endswith(".gph"):
            continue
        p = os.path.relpath(os.path.join(d, f), "tiles").replace("\\", "/")
        partes = p[:-4].split("/")
        nivel = int(partes[0])
        if nivel not in GRAUS:
            continue
        i, g = int("".join(partes[1:])), GRAUS[nivel]
        colunas = int(360 / g)
        x, y = i % colunas * g - 180, i // colunas * g - 90
        if x < E and x + g > W and y < N and y + g > S:
            o = "tiles_regiao/" + p
            os.makedirs(os.path.dirname(o), exist_ok=True)
            shutil.copy2("tiles/" + p, o)
            total += os.path.getsize(o)
            quantos += 1
print(quantos, "blocos", round(total / 1e6), "MB")
with open("valhalla.json") as f:
    c = json.load(f)
c["mjolnir"]["tile_dir"] = os.path.abspath("tiles_regiao")
with open("valhalla_regiao.json", "w") as f:
    json.dump(c, f)
