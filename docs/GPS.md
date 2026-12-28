# GPS: gerar os dados da sua região

O GPS funciona sem internet, com arquivos que **você gera** a partir do OpenStreetMap. Nenhum vem no repositório. O exemplo usa a cidade de São Paulo; troque a caixa pela sua.

A caixa é `sul oeste norte leste`, em graus. Pegue os cantos em [bboxfinder.com](http://bboxfinder.com) ou no próprio openstreetmap.org. Comece pela sua cidade: um estado inteiro também serve, mas demora mais e ocupa mais espaço.

Tudo vai para a pasta `dados-gps/`, fora do git:

```
dados-gps/mapa.pmtiles     o desenho do mapa
dados-gps/rotas.tar        o cálculo de rotas
dados-gps/kokoro/          a voz
```

## 1. Mapa

Com o [go-pmtiles](https://github.com/protomaps/go-pmtiles/releases) (usamos o 1.31.2). Atenção: aqui a ordem é oeste, sul, leste, norte.

```bash
pmtiles extract https://build.protomaps.com/<AAAAMMDD>.pmtiles dados-gps/mapa.pmtiles --bbox=-46.90,-23.80,-46.30,-23.40 --maxzoom=14
```

`<AAAAMMDD>` é uma data recente da lista em [maps.protomaps.com/builds](https://maps.protomaps.com/builds/).

## 2. Rotas

Com o Valhalla (usamos o `pyvalhalla` 3.9.3) e um recorte do [Geofabrik](https://download.geofabrik.de/south-america/brazil.html), numa pasta de trabalho:

1. `pip install pyvalhalla==3.9.3` e baixe o `.osm.pbf` da sua região.
2. Crie a pasta `tiles` e grave o `valhalla.json`: `python -c "import json, valhalla; json.dump(valhalla.get_config(tile_extract='', tile_dir='tiles'), open('valhalla.json', 'w'))"`.
3. Rode `valhalla_build_tiles -c valhalla.json regiao.osm.pbf`. No Windows, chame o `valhalla_build_tiles.exe` do pacote direto, com a pasta `pyvalhalla.libs` no PATH.
4. Recorte: `python <projeto>/ferramentas/gps/recortar-rotas.py -23.80 -46.90 -23.40 -46.30`.
5. Junte o **conteúdo** de `tiles_regiao` num arquivo sem compressão, com as pastas `0/`, `1/` e `2/` na raiz dele: `tar -cf <projeto>/dados-gps/rotas.tar -C tiles_regiao 0 1 2`.

## 3. Voz

Baixe o [kokoro-int8-multi-lang-v1_0](https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2) e extraia em `dados-gps/kokoro/`, com `model.int8.onnx` direto nela. É opcional: sem ela, o resto do GPS funciona. O app já traz gravadas as frases sem nome de rua; o modelo serve para dizer os nomes.

## 4. Lugares, radares e lombadas

Entram no APK, em `app/src/main/assets`. No repositório as duas listas vêm vazias.

```bash
python ferramentas/gps/baixar-osm.py dados-gps/osm -23.70 -46.75 -23.50 -46.55
python ferramentas/gps/gerar-lugares.py dados-gps/osm "São Paulo"
python ferramentas/gps/gerar-avisos.py dados-gps/osm/avisos.json
```

O OpenStreetMap tem algumas casas de pessoas com nome. O gerador tira as que reconhece: olhe a lista antes de publicar a sua. Os testes conferem o formato das duas.

## 5. Região no código

`Regiao.kt` guarda os pontos da viagem simulada. Troque por lugares públicos dentro do seu mapa.

## 6. Pôr no celular

Instale e abra o app uma vez; depois:

```bash
pwsh ferramentas/instalar-gps.ps1                       # celular no cabo
pwsh ferramentas/instalar-gps.ps1 -Aparelho ip:porta    # sem fio
```

Atualizar o app não apaga os arquivos; desinstalar, sim. Confira em Ajustes > Diagnóstico > Simular viagem.

## 7. Trânsito (opcional)

Rota com trânsito e busca por nome usam a [HERE](https://platform.here.com), com **a sua** chave, em `local.properties`:

```
here.apiKey=SUA_CHAVE
```

- Esse arquivo fica fora do git, mas a chave vai dentro do APK. Não distribua o APK.
- Confira na HERE os termos, a cota e o preço do seu plano. O app se limita a 150 rotas e 100 buscas por dia (`ServicoHere.kt`).
- Sem a chave, valem a rota do celular e os nomes de `lugares.tsv`.

## Limites conhecidos

- Radar, lombada e limite de velocidade podem faltar ou estar errados. Vale a placa.
- Nome de rua novo pode levar vários segundos para virar voz num celular intermediário: a frase é preparada antes.
