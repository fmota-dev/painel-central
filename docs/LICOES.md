# Sintoma, causa e saída

Defeitos que apareceram de verdade. Procure aqui antes de investigar do zero.

## Conexão e imagem

| Sintoma | Causa | Saída |
| --- | --- | --- |
| Reconecta e fica preso, tela preta | o USB foi aberto 0,2 s depois da queda, com a central ainda sendo desmontada | esperar 2 s; preso, só encerrar o processo solta (`Reinicio.kt`) |
| Imagem pixelada por segundos | tela parada não gera quadros, e a imagem completa demora a vir | forçar uma completa a cada 1,2 s (`RitmoVideo.kt`) |
| A central engasga com animação | quadros demais | teto de 30 por segundo, 15 na pista, e parar a animação depois de um envio de mais de 0,5 s |
| Conecta, mas a central fica na tela dela | ainda estava ligando | `InicioDaCentral`, ou recolocar o cabo |
| Cai logo depois de conectar | partida do motor corta a energia da central | nada a fazer: volta sozinha |
| Tela virtual preta com o celular apagado | ela apaga junto | o ajudante segura a virtual acesa |

## Toque

| Sintoma | Causa | Saída |
| --- | --- | --- |
| Toque deslocado para um lado | o `STAR` informava a área útil, e não a tela inteira | informar a tela inteira |
| Toque como se a tela estivesse em pé | rotação errada no `VDAT`; na tela virtual, `getDisplay(0).rotation` responde pela virtual | usar a do celular (`TelaPainel.giro`) |
| Botões do alto não respondem | a barra de status do Android ficou de pé, invisível, e engoliu o toque | centro dos botões abaixo de y 52 em 600; pedir foco por um instante e mandar a barra sair |
| Toque some de vez em quando | a tela se refez com o dedo no botão | adiar a atualização até o dedo sair |
| Toque preciso colado na borda não pega | a central o entrega mais para dentro ou para fora | afastar da borda, ou estender a área até a quina |

## Android

| Sintoma | Causa | Saída |
| --- | --- | --- |
| Maps preto ao trocar de tela | ele estava em janelinha (picture-in-picture) | tirá-lo dela antes de abrir na central |
| Maps encolhe ao voltar para o painel | o Android entendeu que a pessoa saiu do app | `FLAG_ACTIVITY_NO_USER_ACTION` |
| Um app em pé vira a tela virtual | pedido de orientação | `setIgnoreOrientationRequest` |
| Janelas do painel somem da central com os Ajustes abertos no celular | eles escondem janelas sobrepostas (tipo 2038) em todas as telas | usar o tipo 2037 (AD-027) |
| Chamadas somem depois de o app reiniciar | o Android não religa o `InCallService` | desligar e ligar o próprio componente |
| Viva-voz sem efeito | `setSpeakerphoneOn` não vale durante a chamada de outro app | `InCallService.setAudioRoute` |
| Adaptador Bluetooth nulo no ajudante | `app_process` nasce sem os módulos | `ActivityThread.initializeMainlineModules` |
| App fechado do nada, "set debug app" | ele foi escolhido em "Selecionar app para depuração" | voltar para Nenhum |
| Tirado o cabo, um app da central pula no celular | o `adbd` reinicia e mata o ajudante antes de ele arrumar a frente | quem devolve o app da pessoa é o próprio painel |

## Xiaomi (MIUI 14, Android 13)

- Sem o início automático, o app não acorda depois de o celular reiniciar: `appops set <pacote> 10008 allow`. **Cada instalação o tira.**
- Reiniciado o processo, a MIUI recusa religar o leitor de notificações, embora o acesso apareça permitido. O estado de verdade está em "Live notification listeners" do `dumpsys notification`. `cmd notification allow_listener` o religa.
- Injetar toque pelo adb exige "Depuração USB (Configurações de segurança)".
- Janela livre (freeform) sai encolhida, e a escala só obedece ao iniciar o app, não ao movê-lo.
- O volume vai além de 100: reserve três dígitos.
- Os botões de navegação somem com `force_fsg_nav_bar`.

## Testes

- **"O celular não responde ao adb":** o painel desligou a depuração 2 min depois do cabo. Religue-a, ou ponha o cartão Depuração USB em "Não mexer" enquanto testa.
- O emulador não reproduz tudo: lá o ajudante sobrevive à retirada do cabo, e no Xiaomi não. Prova no emulador não é prova no carro.
- Uma simulação feita com a mesma suposição errada do código passa no teste. Foi assim que a conta do giro saiu invertida.
- `adb root` derruba o ajudante, que só aceita o usuário do adb.
