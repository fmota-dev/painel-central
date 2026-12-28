# Painel Central

App Android em Kotlin que aparece na multimídia de um carro pelo cabo USB, no lugar do app Hi-Link. A central só recebe imagem e devolve toque; tudo roda no celular. Código, comentários e textos em português.

**Testado com** uma central (Cinoy, `V7.5BT-FK-TP`) e um celular (Xiaomi M2101K6G, Android 13), numa cidade. Fora disso, trate como não provado.

## Comece por aqui

- **A pessoa quer usar no carro dela:** siga o `ADAPTAR.md`, uma etapa por vez, perguntando antes de mudar código.
- **A central conversa de outro jeito:** conduza a pessoa por `docs/MAPEAR.md`. Outra central é ponto de partida, não motivo para desistir.
- **Outra central ou outro celular:** `python ferramentas/diagnosticar.py` antes de supor qualquer coisa, e `docs/COMPATIBILIDADE.md` para ler o resultado.
- **Primeiro uso:** a tela cheia só se oferece depois de um toque dado na central; a ordem está em `ADAPTAR.md`, "A primeira vez".
- **Defeito:** procure o sintoma em `docs/LICOES.md`.
- **Mexer em** `Central.kt`, `Protocolo.kt` ou `ServicoEspelho.kt`: leia `docs/CENTRAL.md`. Em toque, janela ou ajudante: `docs/TELA-CHEIA.md`. Em GPS: `docs/GPS.md`.
- **Por que algo é assim:** `docs/DECISOES.md`. Os comentários do código citam `AD-NNN` de lá.
- **Testar sem o carro:** `ferramentas/emulador/LEIAME.md`.

## Comandos

JDK 21 e, em `local.properties` (fora do git), `sdk.dir` com o SDK do Android.

| O quê | Comando |
| --- | --- |
| Testes, lint e APK | `./gradlew testDebugUnitTest lintDebug assembleDebug` |
| Instalar | `adb install -r app/build/outputs/apk/debug/app-debug.apk`. No Xiaomi, depois: `adb shell appops set br.painelcentral 10008 allow` |
| Preparar a tela cheia (uma vez) | `pwsh ferramentas/ligar-ajudante.ps1` (`-Endereco ip:porta` sem fio, `-Desligar` desfaz) |
| Pôr os dados do GPS no celular | `pwsh ferramentas/instalar-gps.ps1` |
| Fatos do celular e da central, sem dados pessoais | `python ferramentas/diagnosticar.py` (`-s ip:porta` sem fio) |
| Ler o registro | `adb exec-out run-as br.painelcentral cat files/registro.txt` |

Instale **antes** de abrir o painel: depois de um cabo da central, ele desliga a depuração. Os scripts `.ps1` foram usados só no Windows e procuram o `adb` em `%LOCALAPPDATA%\Android\Sdk`; em outro sistema, ajuste a linha `$adb`.

## Regras

- **Segurança de quem dirige vem primeiro.** Teste no carro só parado. Nada novo que peça atenção com o carro andando.
- **O toque da central nunca pode mexer no app aberto no celular**, e o celular nunca pode ficar travado sem o cabo.
- **Regra fica em arquivo sem Android, com teste** (`Regras*.kt`). Teste não se enfraquece para passar.
- **Privacidade:** posição, velocidade, nome de música, nome e texto de mensagem, nome e endereço de aparelho nunca vão ao registro.
- **Permissões:** o `ManifestoTest` confere a lista. Sem SMS e sem acessibilidade.
- **Cada mudança na tela vira imagem no cabo.** Animação custa, e a central engasga.
- **Segredos:** `local.properties` e chaves fora do git; o APK leva a chave da HERE dentro.
- Emulador não é carro: diga sempre onde algo foi provado.

## Código

- `LeitorMensagens.kt`, `FaixaMensagem.kt`, `AudioMensagem.kt`, `RegrasMensagens.kt`: mensagens do WhatsApp, do aviso à resposta; as regras com teste. `QuadroDeToque.kt`: o toque que só vale 1 s depois, comum à faixa da ligação.
- `VistaMensagens.kt`: a lista da viagem. `PecasMensagem.kt`: desenho do aviso e do cartão, comum à central e à simulação. `Simulacao.kt`, `VistaSimulacao.kt`: conversas inventadas, em Ajustes > Diagnóstico; a regra com teste.
- **GPS próprio:** `Regiao.kt` (os pontos da viagem simulada), `RegrasGps.kt` (caminho, navegador, câmera, textos), `LeitorValhalla.kt` (pedidos e respostas do Valhalla) e `SessaoGps.kt` (a viagem, sem tela), com teste. `Gps.kt`: a viagem em uso e a posição, que sobrevivem à tela. `RotasCelular.kt`: o Valhalla no celular. `VistaGps.kt`, `PecasGps.kt`, `EstiloMapa.kt`: o mapa e o que vai sobre ele. `LugaresMapa.kt`: os ícones do mapa sem rota e a legenda, com teste. `LugaresGps.kt`, `VistaAjustesGps.kt`: Casa, Trabalho e favoritos. `DadosGps.kt`: confere os arquivos postos pelo PC. `ViagemSimulada.kt`, `VistaViagem.kt`: Ajustes > Diagnóstico > Simular viagem. `LeitorHere.kt`, `RegrasTransito.kt`, `ServicoHere.kt`: rota e trânsito da HERE, limites e contador. `RegrasConversao.kt`: confere nas ruas do mapa do celular se a HERE manda por conversão proibida. `RegrasTraco.kt`: põe a rota da HERE sobre as ruas do mapa (AD-024), com teste. `RegrasBusca.kt`, `FalaGps.kt`: achar o lugar falado ou digitado. `NomesDoMapa.kt`: os nomes do OpenStreetMap na busca (`assets/lugares.tsv`, vazio até você gerar o seu com `ferramentas/gps/gerar-lugares.py`), com teste. `RegrasAvisos.kt`: radares e lombadas do OpenStreetMap, na rota ou à frente (`assets/avisos.tsv`, vazio até você gerar o seu com `ferramentas/gps/gerar-avisos.py`), com teste. `RegrasVoz.kt`, `VozGps.kt`: o que falar, quando, e o som; as frases gravadas ficam em `assets/voz` (frase nova: `GRAVAR_LISTA=1` no teste e `ferramentas/gps/gravar-frases.py`). `RegrasViagem.kt`, `ServicoGps.kt`: a rota com outro app na frente, com o cabo fora e depois de reiniciar.
- `VistaAlvos.kt`: teste de toque nas bordas, em Ajustes > Diagnóstico.
- `Protocolo.kt`: formato das mensagens. `Dialogo.kt`: respostas à central. Ambos sem Android e com teste.
- `Central.kt`: cabo USB. `ServicoEspelho.kt`: captura e H.264. `RitmoVideo.kt`: imagens completas e limite de quadros, com teste.
- `VistaAjustes.kt`, `VistaDiagnostico.kt`, `RegrasAjustes.kt`: menu de ajustes e ferramentas de teste. `Clareamento.kt`, `Clareador.kt`: brilho, contraste e cor da imagem que vai para a central; as contas com teste. `RegrasToque.kt`, `RegrasJanela.kt`: medida do toque e tela cheia, com teste.
- `RegrasPainel.kt`: decisões do painel, sem Android e com teste. `TelaPainel.kt`: USB, pedido de captura e troca entre as vistas. `BotaoVoltar.kt`: botão e barra sobre os outros apps.
- `VistaInicio.kt`, `VistaPlayer.kt`, `VistaTemas.kt`, `VistaCarro.kt`: as telas, montadas com as peças de `Desenho.kt`, em medidas do desenho de 1000x450.
- `VistaPista.kt`, `RegrasPista.kt`: o carro da tela inicial, a pista que corre e a entrada ao conectar; as regras com teste.
- `CarroGirado.kt`, `RegrasGiro.kt`: o desenho do carro em qualquer posição e cor, e o dedo que o gira; as regras com teste. As imagens (`assets/carro`) saem de `ferramentas/carro` (`LEIAME.md` lá).
- `MusicaGps.kt`: a música sobre o mapa do GPS.
- `RegrasPlayer.kt`, `PecasPlayer.kt`: as três visualizações do player (AD-019): lugares, véu sobre a capa, cor tirada dela e desfoque; as regras com teste.
- `TelaDividida.kt`, `RegrasDividida.kt`: mapa de um lado e painel do outro, lado do toque e zoom; as regras com teste.
- `ServicoLigacao.kt`: chamadas do telefone, entregues pelo Android. `FaixaLigacao.kt`: a faixa sobre o mapa ou o painel. `RegrasLigacao.kt`: o que ela mostra, onde e quando aceita toque, com teste.
- `SomDoCarro.kt`, `VistaBluetooth.kt`, `RegrasBluetooth.kt`: conectar o Bluetooth do carro, a lista de aparelhos e quando pedir, com teste.
- `CelularLivre.kt`, `RegrasCelularLivre.kt`: o toque lido direto da central pelo ajudante (`ToqueTomado`, em `ProcessoAjudante.kt`), que deixa o celular livre (AD-026); as regras com teste.
- `RegrasCamera.kt`: que câmera abrir e quando ela acabou, com teste. Quem abre e devolve a trava é o `ServicoEspelho.kt`.
- `Depuracao.kt`, `RegrasDepuracao.kt`: ligar a depuração com o cabo e desligá-la 2 min depois de ele sair; as regras com teste.
- `RegrasCabo.kt`: quando abrir o USB, quando desistir da conexão e quando refazê-la, com teste. `Reinicio.kt`: encerra e reabre o app.
- `ProcessoAjudante.kt`: processo com o usuário do adb, que cria a tela virtual e injeta o toque. `Ajudante.kt`: lado do app. `TelaCentral.kt`: o painel dentro da tela virtual. `RegrasAdb.kt`: mensagens da depuração, com teste. `BotoesAndroid.kt`: esconde os botões do Android no modo com faixas.
- `Temas.kt`, `Velocidade.kt`, `RegrasMusica.kt`: regras com teste. `Musica.kt`: sessões de mídia.

## Falta provar

Contribuições com teste de verdade são bem-vindas:

- Qualquer outra central, celular ou versão do Android.
- Ligação de verdade atendida pela central com outro app aberto no celular.
- A conexão refeita sozinha quando a central ainda está ligando (`InicioDaCentral`).
- Foto, áudio e resposta de mensagem de verdade pela central.
- Brilho, contraste e cor da imagem, vistos na central.
- Uso longo e pausa na marcha à ré.
