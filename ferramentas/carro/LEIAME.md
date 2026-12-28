# O carro que gira

O painel não roda 3D: mostra 72 imagens prontas, uma a cada 5 graus. Cada posição `NN` tem dois arquivos em `app/src/main/assets/carro`:

- `NN.webp`: o carro inteiro, com a lataria em cinza.
- `NNp.webp`: só a lataria. No vermelho, quanto da cor entra; no verde, o brilho que se soma. É assim que a cor troca na hora.

## Refazer

1. Baixe o modelo [Honda Civic 2008](https://sketchfab.com/3d-models/honda-civic-2008-854de0e9bed145aaa695d3eb41cfbde0), de geraballz (CC BY 4.0; pede conta no site), e salve como `ferramentas/carro/modelo/civic.glb`.
2. `python ferramentas/carro/gerar-giro.py <pasta temporária>` e abra `http://127.0.0.1:8766/giro.html`. Precisa de Pillow e numpy.

## Outro carro

Troque o `civic.glb` por um modelo cuja licença permita uso e mudança, e guarde o crédito: ele aparece em `VistaCarro.kt` e no `LICENCAS.md`. `modelo/carro.js`, `frente.js` e `roda.js` mexem em peças deste modelo pelo nome; num outro, comece removendo esses ajustes e veja o resultado em `modelo/index.html`:

```bash
python -m http.server 8765 --bind 127.0.0.1 -d ferramentas/carro/modelo
```

A frente do carro aponta para +Z. As lanternas que acendem na tela inicial têm posição fixa sobre a imagem da traseira: confira em `VistaPista.kt`.
