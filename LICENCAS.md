# Licenças do que não é nosso

O código deste repositório é MIT (`LICENSE`). Estas partes têm licença própria:

| O quê | Onde | Licença |
| --- | --- | --- |
| Modelo 3D "Honda Civic 2008", de geraballz ([Sketchfab](https://sketchfab.com/3d-models/honda-civic-2008-854de0e9bed145aaa695d3eb41cfbde0)), modificado | imagens de `app/src/main/assets/carro` e de `docs/imagens` | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/): manter o crédito, que está também na tela Cor do carro |
| Fonte Saira | `app/src/main/res/font` | SIL OFL 1.1 (`docs/licencas/saira-OFL.txt`) |
| Letras do mapa, Noto Sans | `app/src/main/assets/fontes` | SIL OFL 1.1 (`docs/licencas/noto-OFL.txt`) |
| Gradle Wrapper | `gradlew`, `gradlew.bat`, `gradle/wrapper` | Apache 2.0 |
| Frases gravadas com a voz do modelo Kokoro | `app/src/main/assets/voz` | modelo sob Apache 2.0 |
| sherpa-onnx 1.13.8 | baixado pelo build, fora do git | Apache 2.0, com o **espeak-ng (GPL-3.0)** dentro |
| MapLibre, valhalla-mobile, Moshi | dependências do Gradle | as de cada projeto |
| Dados do OpenStreetMap que você gerar | `lugares.tsv`, `avisos.tsv`, mapa e rotas | ODbL: creditar "© colaboradores do OpenStreetMap" |

**Vai distribuir o APK pronto?** Ele leva o espeak-ng junto, e a GPL-3.0 passa a valer para o conjunto que você entrega. Leva também a sua chave da HERE, que dá para extrair. Compartilhe o código, e não o APK.

Honda, Civic, Waze, Google Maps, YouTube, WhatsApp, HERE, Xiaomi e os outros nomes são marcas dos seus donos. Este projeto não tem ligação com nenhum deles.
