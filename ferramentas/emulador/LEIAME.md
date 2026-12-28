# Testar sem o carro

A cópia montada por `montar-copia.sh` troca o cabo por uma central simulada: a imagem que iria à central vai para um arquivo, e o "cabo" é um arquivo que se cria e apaga. O projeto não é alterado.

Escrito para Windows com Git Bash, JDK 21 em `JAVA_HOME` e o SDK em `%LOCALAPPDATA%`. Compile o projeto uma vez antes (`./gradlew assembleDebug`): a cópia usa a biblioteca de voz que ele baixa e o seu `local.properties`.

1. Emulador: Android 13 (`system-images;android-33;default;x86_64`), 1080x2400, 440 dpi, `-port 5580 -no-window -gpu swiftshader_indirect`.
2. `ferramentas/emulador/montar-copia.sh` e instalar o APK que ele mostra com `adb -s emulator-5580 install -r -g`.
3. `. ferramentas/emulador/comandos.sh`
4. Abrir o app uma vez, para a pasta dele existir, e rodar `pwsh ferramentas/ligar-ajudante.ps1 -Aparelho emulator-5580`.
5. O emulador não tem central para medir o toque. Com o app fechado (`am force-stop`), diga que ele vem como fração: em `shared_prefs/ajustes.xml`, `<string name="modoToque">FRACAO</string>` dentro do `<map>`. O cartão Tela cheia aparece nos Ajustes; toque nele até "Ligada" e crie o arquivo `cabo`.
6. Opcional, para o GPS: `pwsh ferramentas/instalar-gps.ps1 -Aparelho emulator-5580`.

| Atalho | O que faz |
| --- | --- |
| `a ...` | `adb` no emulador, com limite de 20 s |
| `t x y` | toca no ponto da imagem de 1000x600 (tela cheia) |
| `quadro nome` | último quadro que a central receberia, em PNG (precisa do ffmpeg) |
| `topo`, `telas`, `pid` | quem está na frente, telas virtuais, ajudante |

Arquivos em `files/` do app, criados com `a shell run-as $K touch files/<nome>`:

| Arquivo | Simula |
| --- | --- |
| `cabo` | cabo ligado; apagar é tirar o cabo |
| `mudo` | central que conecta e não responde |
| `preso` | central que para de receber |
| `lento` | um envio de 0,7 s, uma vez; o arquivo some sozinho |
| `som` | som por Bluetooth conectado |
| `musica` | música tocando, com o nome escrito no arquivo; a capa é `capa.jpg`, se houver |
| `volume` | o nível mostrado, como o do Xiaomi, que passa de 100 |
| `dacentral` | os toques passam a valer como vindos da central, e não do dedo |
| `rota` | mapa de mentira em rota: vira janelinha ao sair dele |

WhatsApp de mentira (é preciso ligar Mensagens nos Ajustes): `am broadcast -f 0x20 -n br.painelcentral/.Zap --es quem Mae --es texto oi`. Outras opções: `--es de Tia --ez grupo true` (grupo), `--ez foto true` (usa `files/foto.jpg`), `--ei atras 7200` (antiga), `--ez apaga true` (lida em outro lugar), `--ez morta true` (recusa a resposta). Sem `quem`, a cópia cai. As respostas vão para `files/respostas`; com `files/calado`, a notificação não volta com a resposta. Áudio: `.opus` em `/sdcard/Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Voice Notes/<pasta>/`, com a duração no texto (`🎤 Mensagem de voz (0:12)`).

Cabo tirado com outro app na frente: ao ligar de novo, abrir o painel à mão (`am start`), o que o USB de verdade faz sozinho.

Velocidade: `a emu geo fix -46.6 -23.5 700 10 <nós>`, uma vez por segundo (km/h dividido por 1,852).

Bluetooth, em `/data/local/tmp/` do emulador: `bt-pareados` (uma linha por aparelho, `endereço|nome|1` se conectado), `bt-resposta` (o que o Android responderia: 0 pedido, 1 ligando, 2 desligado, 3 recusado; sem o arquivo, vale o Bluetooth do emulador) e `bt-pedidos`, onde cada pedido fica anotado.

As atividades `.Retrato` (app em pé) e `.Janelinha` (app que vira janelinha, como o Maps) só existem na cópia. O Waze e o Maps abrem `.Mapa`, um mapa de mentira que mostra onde foi tocado e o zoom.

**Varredura dos toques:** `python ferramentas/emulador/varrer-toques.py [-v] [TELA ...]`, com `cabo` e `dacentral` no lugar, toca em todo botão e aponta o que não pega, o coberto, o pequeno, a palavra quebrada e o texto cortado; `ATUAL` usa a tela aberta. Durante ela os botões só anotam o toque. Uma tela também se abre com `echo GPS > files/vista`.

**Depuração automática:** o cabo simulado não a aciona, a não ser que o cartão Depuração USB seja ligado com o "cabo" no lugar: 2 min depois de tirá-lo, o app desligaria a depuração do emulador.

**Não aparece aqui:** o comportamento da central de verdade, a MIUI e um aparelho Bluetooth conectando. `adb root` derruba o ajudante, que só aceita o usuário do adb; `adb unroot` resolve.

**Toque da central com o celular livre:** `adb shell sh /data/local/tmp/central-falsa.sh 60`, depois de copiar `ferramentas/emulador/central-falsa.sh` para lá, liga uma tela de toque USB falsa, multitoque como as de verdade, por 60 s, com o celular informado a 90 graus. Cada linha `x y` (em 1000x600) escrita em `/data/local/tmp/dedos` vira um toque dela. Ao acabar o tempo o aparelho some, como na queda do cabo.
