# Adaptar para outro carro, central ou celular

Escrito para um assistente de IA conduzir, mas serve para uma pessoa. Siga as etapas em ordem: cada uma pode mudar o caminho antes de gastar tempo na seguinte.

**Regras para o assistente**

- Pergunte uma etapa por vez, em linguagem simples. Muita gente que chega aqui não programa.
- Diga o que é certeza e o que é suposição. Só uma central e um celular foram testados.
- Prove no emulador com a central simulada (`ferramentas/emulador/LEIAME.md`) antes de pedir um teste no carro. Teste no carro, só parado.
- Nunca peça para desligar o Play Protect ou o antivírus, nem para gravar algo na central.
- Não coloque no git chave da HERE, `local.properties`, endereço de casa, placa ou registro do app.

## 1. A central serve?

Pergunte:

1. Marca e modelo da central. Há foto da tela de versão, em Ajustes?
2. Ela já espelhou um celular Android pelo cabo? Com que app?
3. O toque na central controlava o celular?

| Resposta | O que significa |
| --- | --- |
| Espelha com o **Hi-Link** (`com.mirror.hsn`) | Mesmo protocolo, em princípio. Siga |
| Versão parecida com `V7.x…-FK-TP`, placa `SK-848…` | Mesma família. Boa chance |
| Espelha com outro app, por Wi-Fi ou com depuração USB | Conversa provavelmente diferente. Mapeie primeiro: `docs/MAPEAR.md` |
| É Android por dentro, ou tem CarPlay ou Android Auto | Outro caminho, com partes aproveitáveis: tabela da etapa 1 de `docs/MAPEAR.md` |
| Só tem Bluetooth e pendrive | O caso mais difícil: não achamos como mandar imagem a ela |

Não encerre a conversa por a central ser diferente. Diga o que muda, o que é incerto e qual é o próximo passo barato para descobrir.

## 2. Junte os fatos, sem adivinhar

A forma de conversar muda de uma central para outra, e o comportamento muda de um celular para outro. Antes de mexer no código, rode, com a depuração ligada:

```bash
python ferramentas/diagnosticar.py              # ou -s ip:porta, pelo Wi-Fi
```

Ele só lê. Melhor **logo depois de ligar o cabo na central**, porque o Android guarda por um tempo o que ela fez. Compare o resultado com `docs/COMPATIBILIDADE.md`, que diz, para cada diferença, o que ela causa e onde mexer.

## 3. Ela se apresenta como a nossa?

A central vira "acessório USB" do Android e diz fabricante e modelo. O app só reconhece estes:

```
fabricante: AMirroring      modelo: com.mirror.hsn
```

O diagnóstico mostra os nomes com o cabo ligado nela. Se os nomes forem outros mas o protocolo for o mesmo, mude em dois lugares: `app/src/main/res/xml/central.xml` e `Central.ehCentral`, em `Central.kt`.

Conectou e nada aparece? Leia o registro do app (comando no `AGENTS.md`). O esperado é `SYNC`, depois `STAR` com o tamanho da imagem. Mensagens que o app não entende indicam outro protocolo: siga `docs/MAPEAR.md`, a partir da etapa 4.

## 4. O celular serve?

- **Android 13** é o único testado. O app instala a partir do 8.0; as mensagens pedem o 11; **a tela cheia por tela virtual, as ligações e o celular livre, o 12**. Abaixo disso, conte com faixas pretas. Acima do 13, espere surpresas: a tela cheia usa partes internas do Android, que mudam a cada versão (`ProcessoAjudante.kt`).
- **Processador ARM de 64 bits.**
- **Xiaomi** tem armadilhas próprias, em `docs/LICOES.md`. Samsung, Motorola e outras não foram testadas: o que conferir em cada uma está em `docs/COMPATIBILIDADE.md`.

## 5. Deixar com a cara do carro

| O quê | Onde |
| --- | --- |
| Nome do app | `app/src/main/res/values/strings.xml` |
| Cor inicial e lista de cores | `CorCarro`, em `Carro.kt` |
| Desenho do carro (72 imagens do giro) | `app/src/main/assets/carro`; como gerar, em `ferramentas/carro/LEIAME.md` |
| Ícone | `res/drawable/icone_*.xml` |
| Temas | `Temas.kt` (o teste confere se os textos são legíveis) |
| Atalhos da tela inicial (Waze, Maps…) | `RegrasPainel.kt`, e `<queries>` no manifesto |

Para publicar o seu, troque também o identificador do app, **sem renomear pastas, classes nem o `namespace`**. Mudam juntos: `applicationId` (`app/build.gradle.kts`), `PACOTE` e `AUTORIDADE` (`ProcessoAjudante.kt`), `android:authorities` do ajudante (manifesto) e o `br.painelcentral` dos comandos em `ferramentas/`. Nomes de classe, como `br.painelcentral.ProcessoAjudante`, ficam como estão.

## 6. Tamanho da tela e toque

A nossa central pede 1000x600. O painel é desenhado em 1000x600 (tela cheia) ou 1000x450 (com faixas), em `Medidas.kt`.

- **Outra proporção:** o pedido vem no `STAR`. Mude `ALTURA_CHEIA` e confira tela por tela no emulador.
- **Botão que a central põe sobre a imagem:** `BOTAO_DA_CENTRAL`, em `Medidas.kt`, reserva o canto de baixo à esquerda. Se na sua ele fica em outro lugar, mude a caixa.
- **Toque fora do lugar:** use Ajustes > Diagnóstico > teste de alvos, pela central, e leia no registro onde cada toque caiu. A explicação está em `docs/TELA-CHEIA.md`.

## 7. GPS da sua região

Siga `docs/GPS.md`: mapa, rotas, lugares e radares saem do OpenStreetMap. Depois ajuste `Regiao.kt`. O trânsito é opcional e pede uma chave própria da HERE. Os textos e a voz são em português do Brasil.

Não quer GPS? Não gere nada: o painel avisa que faltam os dados, e os atalhos do Waze e do Maps seguem funcionando.

## 8. Provar

1. `./gradlew testDebugUnitTest lintDebug assembleDebug` sem falha.
2. Emulador com a central simulada: tela inicial, um app, música, tirar e pôr o cabo.
3. Celular, na ordem da primeira vez, abaixo.
4. **Carro parado**, já com a tela cheia: a imagem aparece? O toque cai no lugar certo? Waze abre? Tirou o cabo, o celular volta ao normal?
5. Deu errado? Anote a hora, traga o registro e procure o sintoma em `docs/LICOES.md` antes de mudar o código.

### A primeira vez

A tela cheia não vem pronta: o app precisa antes medir **como a sua central manda o toque**, e só ela pode mostrar isso.

1. Instale o APK, abra o painel uma vez e permita sobrepor a outros apps, em Ajustes > Permissões.
2. No PC: `pwsh ferramentas/ligar-ajudante.ps1`. No Xiaomi, ligue antes "Depuração USB (Configurações de segurança)".
3. No carro, parado, ligue o cabo e aceite a captura, se o Android perguntar. A imagem vem **com faixas pretas**: é o esperado.
4. **Toque uma vez no painel pela central.** O registro anota `Toque da central: faixa …`, com o modo.
5. Tire o cabo. No Wi-Fi, abra Ajustes: se o modo foi "fração", agora existe o cartão **Tela cheia**. Toque nele, aceite a pergunta do Android marcando "Sempre permitir" e espere "Ligada".
6. Volte ao carro: a imagem agora ocupa a tela toda.

**A depuração sumiu?** É o app: com a tela cheia em uso, ele desliga a depuração e o modo desenvolvedor 2 min depois de o cabo sair, para os apps de banco abrirem. Enquanto testa, deixe o cartão Depuração USB em "Não mexer".

O cartão não apareceu? Rode `python ferramentas/diagnosticar.py` e veja a linha do toque. "Não deu para medir" quer dizer que faltou a permissão do passo 2.
