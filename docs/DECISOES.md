# Decisões

O porquê do que parece estranho no código. Os comentários citam estes números. Mude à vontade no seu; aqui está o que se perde.

## Base

- **Kotlin nativo e quase sem dependências.** As que existem são do GPS (AD-003).
- **Tela virtual com um ajudante do adb**, e não acessibilidade: é o único caminho que acerta o toque nos outros apps com a central mandando fração (`docs/TELA-CHEIA.md`).
- **Sem SMS e sem acessibilidade.** O Play Protect bloqueia apps com acesso a notificações combinado a isso, e o projeto não precisa.
- **`DUMP` só em `Diagnosticos.kt`**, que devolve só números. Um teste confere.
- **O player nunca cobre o mapa.** Sobre outro app fica só um botão.
- **YouTube pergunta "Só com o carro parado".** É lembrete, não bloqueio.
- **Só o carro da tela inicial anima**, e para sozinho se a central engasgar.
- **Ligação e mensagem começam sem o nome**, com um olho que o mostra só daquela vez: há passageiros. Os botões ignoram o toque no primeiro segundo, para o que ia ao mapa não atender.
- **Mensagens:** três frases prontas, com 3 s para cancelar; nada é lido em voz alta. Foto só com o carro parado. Áudio só quando há certeza de que é o daquela conversa. Nada é gravado.
- **Chamada por `InCallService`**, com permissão dada pelo adb: age sobre a chamada certa, e o viva-voz vale só para ela.
- **O som do carro conecta sozinho** no aparelho escolhido, e nunca toma o lugar de outro que já esteja tocando.
- **Tema automático pelo sol**, calculado no celular. Sensor de luz descartado: bolso, suporte e túnel trocariam na hora errada.

## Numeradas

| Nº | Decisão | Por quê |
| --- | --- | --- |
| AD-001 | O GPS encerra a rota por um botão próprio | sair da rota não pode depender de achar um menu |
| AD-002 | Os resultados mostram o nome real do lugar; só Casa e Trabalho mostram o tempo antes de escolher | cada tempo custa um pedido ao serviço de rotas |
| AD-003 | Dependências nativas (MapLibre, valhalla-mobile, sherpa-onnx 1.13.8) e dados fora do APK | sem internet não haveria mapa, rota nem voz. A 1.13.8 é a última que fala português com esse modelo |
| AD-004 | Posição vinda da busca da HERE nunca é gravada; só o código do lugar e o texto da pessoa | a resposta pede para não ser guardada (`no-store`) |
| AD-005 | Alfinete no fim da rota e ponto na partida | sem eles não se vê o sentido na tela dos caminhos |
| AD-006 | Até três paradas, em ordem | mais que isso não cabe legível |
| AD-007 | O GPS também abre no celular sem o cabo | dá para preparar a rota antes de sair |
| AD-008 | Botão de mira sempre à vista, e o carro não some ao arrastar o mapa | achar o caminho de volta com um toque |
| AD-009 | Botões de zoom ao lado da mira, e pinça no celular | a central só manda um dedo |
| AD-010 | Cada conversão da HERE é conferida no mapa do celular; discordando, vence a proibição | a HERE mandava virar onde a placa proíbe |
| AD-011 | Encerrar e Parada a um toque; mapa claro de fundo quase branco, com rota roxa | amarelo e laranja se confundiam com o trânsito lento |
| AD-012 | O MapLibre desenha dentro da tela (`textureMode`) | em superfície à parte, ficava preto na tela virtual com o carro parado |
| AD-013 | Sem rota, o mapa mostra lugares do mapa do celular, com legenda | não gasta pedidos nem internet |
| AD-014 | A busca junta a HERE com os nomes do OpenStreetMap; onde discordam, aparecem os dois | não há como saber dali qual está certo |
| AD-015 | Aviso de radar fixo (com voz) e de lombada (sem voz), do OpenStreetMap | o limite da rua vem de outra fonte e pode divergir |
| AD-016 | O carro é um conjunto de 72 imagens prontas, com a pintura à parte | 3D rodando pesa, e cada quadro vira imagem para a central |
| AD-017 | Música sobre o mapa num cartão que some em 8 s | não esconder a rua |
| AD-018 | Velocidade a 80% e carro a 115% do desenho, ajustáveis | gosto; mude em `Tamanhos.PADRAO` |
| AD-019 | Três visualizações do player; zoom do mapa fora dele | |
| AD-020 | A depuração liga com o cabo e desliga 2 min depois | apps de banco e do governo recusam celular com ela ligada |
| AD-021 | Reiniciado o celular, o app reabre a porta da tela cheia sozinho, só no Wi-Fi | sem isso a tela cheia falharia no carro, longe do PC |
| AD-022 | Sem rota, o carro é desenhado na rua mais perto, até 40 m | o GPS cru o punha no meio das casas; só o desenho muda |
| AD-023 | O botão da visualização do player aceita o toque até a quina | a central entrega o toque dali mais para fora |
| AD-024 | A rota da HERE é desenhada sobre as ruas do mapa do celular | os dois mapas não coincidem, e a linha caía na mão contrária |
| AD-025 | Nenhum botão com o centro acima de y 52 (em 600) | ali fica a barra de status, que às vezes não some e engole o toque |
| AD-026 | Com o cabo, o ajudante toma o toque da central e o celular fica livre; sem conseguir, volta a trava | usar a câmera ou responder algo sem perder o painel |
| AD-027 | Janelas do painel sobre os apps são do tipo 2037, e não 2038 | os Ajustes do Android escondem as 2038 de todas as telas |
