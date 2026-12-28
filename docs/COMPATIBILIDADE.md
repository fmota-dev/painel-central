# O que muda de uma central e de um celular para outro

Duas coisas variam, e se misturam: **como a central conversa** e **como o celular se comporta**. O mesmo app pode funcionar num par e falhar noutro com só uma das duas diferente. Este documento separa as camadas, para achar em qual está a diferença antes de mudar o código.

Só um par foi provado: central Cinoy `V7.5BT-FK-TP` com Xiaomi M2101K6G, Android 13. A coluna "testado" vale para ele; o resto do que está aqui é o que **pode** mudar.

Junte os fatos com `python ferramentas/diagnosticar.py`.

## O caminho, camada por camada

Vá na ordem. Uma camada só pode funcionar se a de cima funcionou.

| # | Camada | Pergunta | Se falhar |
| --- | --- | --- | --- |
| 1 | Cabo | O celular entra em modo acessório? | cabo só de carga, porta errada, ou central que usa outro modo |
| 2 | Identidade | Que fabricante e modelo ela informa? | o app nem é chamado |
| 3 | Conversa | Chegam `SYNC` e `STAR`? | outro protocolo |
| 4 | Imagem | Ela mostra o vídeo? | tamanho, taxa ou quadro inicial |
| 5 | Toque | O dedo cai onde deveria? | outra conta de posição ou giro |
| 6 | Tela cheia | O ajudante liga e cria a tela virtual? | versão do Android ou fabricante do celular |
| 7 | Celular livre | O ajudante toma o toque? | permissão do adb ou outro aparelho de toque ligado |
| 8 | Queda e volta | Reconecta sem ajuda? | tempo da central ou do celular |

## Diferenças da central

| O que varia | Testado | Como saber na sua | Onde mexer |
| --- | --- | --- | --- |
| Modo do cabo | acessório USB (AOA) | diagnóstico: "Entrou em modo acessório" | se ela espelha por **adb**, como as mais antigas da família, falta escrever outro transporte; o caminho está em `docs/MAPEAR.md` |
| Identidade | `AMirroring` / `com.mirror.hsn` | diagnóstico, com o cabo ligado | `res/xml/central.xml` e `Central.ehCentral` |
| Formato das mensagens | XOR nos bytes 4 a 63, chave nos 16 a 19 | registro com "Leitura não reconhecida" e os bytes | `Protocolo.kt`; faça primeiro um teste com os bytes que vieram |
| Comandos | `SYNC`, `STAR`, `VCTL`, `LIVE` | registro com "Comando sem tratamento" (`VDAT` ali é normal) | `Dialogo.kt` |
| Tamanho pedido | 1000x600 | registro: "STAR: a central pediu" | `Medidas.kt`; o app aceita de 160x120 a 1920x1080, mas o painel foi desenhado em 5:3 |
| Taxa e quadros | pede 12 Mbps, vai bem com 6 e até 30 quadros | imagem suja, ou "parou de receber" | `Dialogo.BITRATE_MAXIMO`, `RitmoVideo.kt` |
| Como manda o toque | fração, faixa 1024x1024, vários dedos | registro: "Toque da central: faixa" | medido sozinho (`MedidaToque.kt`) |
| Giro do toque | segue a rotação informada em cada `VDAT` | toque espelhado ou trocado de eixo | `TelaPainel.giro`, `RegrasCelularLivre.kt` |
| Dedos | só um chega pela central testada | a pinça não funciona | por isso há botões de zoom |
| Botão dela sobre a imagem | canto de baixo, à esquerda | toque que abre um menu dela | `Medidas.BOTAO_DA_CENTRAL` |
| Rádio Bluetooth | aparece no celular como teclado com toque | diagnóstico, "Aparelhos de toque" | já ignorado; um rádio que não se identifique como Bluetooth derruba o celular livre |
| Tempo para ligar | alguns segundos | primeira conexão sem imagem | `InicioDaCentral`, em `RegrasCabo.kt`: os limites saíram desta central |
| Ligação | toma a tela, se deixarem | a tela troca ao tocar | opção de chamadas do Bluetooth, no celular |

## Diferenças do celular

| O que varia | Testado | Risco nos outros | Onde olhar |
| --- | --- | --- | --- |
| Versão do Android | 13 | a tela virtual e o toque injetado usam partes internas do Android, que mudam de nome e de regra a cada versão | `ProcessoAjudante.kt` (já há caminhos diferentes por versão), log em `/data/local/tmp/painel-ajudante.log` |
| Bloqueio do fabricante | MIUI: pede "Depuração USB (Configurações de segurança)" e o início automático | cada marca tem o seu: economia de bateria, apps em suspensão, bloqueio de instalação | `docs/LICOES.md`, parte do Xiaomi |
| Acesso a `/dev/input` | o usuário do adb está no grupo `input` | sem ele não há celular livre; a tela cheia segue com a trava | diagnóstico: "O adb lê os aparelhos de entrada" |
| Tirar o cabo | o Android reinicia a depuração e mata o ajudante | outro celular pode mantê-lo vivo, como o emulador faz | os dois casos estão tratados em `CelularLivre.kt`; confira |
| Modo do USB | mudar o modo também derruba o ajudante | ordem e tempo diferentes | `RegrasCabo.kt` |
| Porta 5555 | sobrevive até reiniciar | pode não reabrir sozinha | `Religador.kt`, `ClienteAdb.kt` |
| Proporção e furo da câmera | 1080x2400, barra de status de 93 pontos | a barra pode cobrir outra altura e engolir o toque do alto | AD-025, em `docs/DECISOES.md` |
| Codificador de vídeo | Qualcomm (`OMX.qcom`) | outro chip pode recusar os ajustes ou mandar quadros de outro jeito | `ServicoEspelho.kt`, parte do `MediaFormat` |
| Volume | vai além de 100 | escala diferente | só visual |
| App de telefone | Telefone do Google | outro pode desenhar a chamada por cima | `ServicoLigacao.kt`, `ProcessoAjudante.kt` |
| Processador | ARM de 64 bits | 32 bits não é atendido | `abiFilters`, em `app/build.gradle.kts` |

## Como investigar um par novo

1. **Rode o diagnóstico** depois de uma tentativa com o cabo. Ache a primeira camada que falhou.
2. **Compare com o app original da central**, se ele funciona no mesmo celular. Funciona com ele e não com este: a diferença está no protocolo ou no tempo. Não funciona com nenhum: é o cabo, a central ou o celular.
3. **Mude uma coisa por vez** e guarde o registro de cada tentativa, com a hora.
4. **Transforme o que descobriu em teste**: os bytes recebidos em `ProtocoloTest` ou `DialogoTest`, os tempos em `RegrasCaboTest`.
5. **Copie o comportamento para a central simulada** (`ferramentas/emulador`), para não depender do carro a cada tentativa.
6. Anote no documento o que foi medido e o que ainda é suposição.

Achou uma combinação que funciona? Conte numa issue: marca e versão da central, modelo e Android do celular, e o que precisou mudar. **Leia o texto do diagnóstico antes de colar** e não publique número de série, placa ou endereço.
