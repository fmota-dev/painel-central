# Painel Central

App Android que transforma uma multimídia simples de carro, daquelas sem Android, num painel com velocidade, música, GPS próprio e os seus apps em tela cheia. A central vira tela e toque; quem trabalha é o celular, pelo cabo USB.

Nasceu num Honda Civic 2009, no lugar do app Hi-Link que a central pede. Não modifica a central: tirou o cabo, ela volta a ser o que era.

![Tela inicial](docs/imagens/inicio.png)

## O que faz

- Painel com hora, velocidade, música, volume e bateria do celular, com temas de dia e de noite.
- Waze, Maps, YouTube, YT Music e Telefone em tela cheia, com o toque da própria central, ou o mapa de um lado e o painel do outro.
- GPS próprio, com mapa e rota sem internet, voz, radares, busca e trânsito opcional.
- Ligações e mensagens do WhatsApp na central.
- O celular continua livre para outra coisa enquanto a central mostra o painel.
- Reconecta sozinho quando a central trava.

## E na minha central?

Há dois pontos de partida:

- **Ela espelha o celular pelo cabo com o app Hi-Link** (menu com nome parecido com "Phone Link"): é a mesma conversa da nossa, em princípio. Vá para o [ADAPTAR.md](ADAPTAR.md).
- **Ela espelha de outro jeito, ou você não sabe:** o [docs/MAPEAR.md](docs/MAPEAR.md) ensina a descobrir como a sua conversa, com a ajuda de uma IA, como foi feito aqui. Só uma parte pequena do projeto conhece a central; o painel, o GPS e o resto tendem a ser aproveitados.

Foi testado em **uma** central (Cinoy, software `V7.5BT-FK-TP`, placa SK-848) com **um** celular (Xiaomi, Android 13). O que muda de um par para outro está em [docs/COMPATIBILIDADE.md](docs/COMPATIBILIDADE.md).

## Perguntas frequentes

- **Funciona no meu carro (Onix, HR-V, Corolla…)?** O que importa é a central, não o carro. Se ela espelha o celular, dá para tentar: direto, se usa o Hi-Link, ou [mapeando a sua](docs/MAPEAR.md).
- **Minha central só tem Bluetooth e USB para música.** É o caso mais difícil: a central precisa saber receber imagem, e não achamos caminho sem mexer no sistema dela.
- **Tem para iPhone?** Este app é só Android. O que se aprende sobre a central vale para os dois, mas o app do iPhone teria de ser outro.
- **Minha central é Android.** Então talvez nem precise do cabo: as telas daqui podem servir de base para um app instalado nela.
- **É Android Auto?** Não. É espelhamento, com um painel próprio desenhado para a tela da central.
- **Precisa trocar o sistema da central ou de senha de fábrica?** Não. Nada nela é modificado.
- **Lê dados do carro (OBD2)?** Ainda não. A velocidade vem do GPS do celular.
- **Como o toque acerta o lugar?** O app mede como a central manda o toque, em vez de usar um ajuste fixo: [docs/TELA-CHEIA.md](docs/TELA-CHEIA.md).

## Adaptar com uma IA

O projeto foi escrito para isso. Baixe o repositório, abra a pasta no seu assistente de código (Claude Code, Cursor, Copilot, Gemini CLI ou outro que leia arquivos) e cole:

```text
Leia o AGENTS.md e o ADAPTAR.md deste projeto. Quero usar este app no meu carro.
Me faça as perguntas do ADAPTAR.md, uma etapa de cada vez. Se a minha central conversar
de outro jeito, me guie pelo docs/MAPEAR.md. Só então adapte o projeto. Teste no emulador com a central
simulada antes de me pedir para testar no carro.
```

Prefere fazer à mão? O mesmo [ADAPTAR.md](ADAPTAR.md) serve de passo a passo.

## Compilar

Precisa do JDK 21 e do SDK do Android (plataforma 37 e NDK 27.1.12297006). As ferramentas usam também Python 3 e [PowerShell 7](https://learn.microsoft.com/powershell/scripting/install/installing-powershell) (`pwsh`; o que vem no Windows é o 5.1). Os scripts `.ps1` e os do emulador só foram usados no Windows e procuram o `adb` em `%LOCALAPPDATA%\Android\Sdk`: em outro sistema, ajuste o caminho.

```bash
echo "sdk.dir=/caminho/do/Android/Sdk" > local.properties
./gradlew testDebugUnitTest lintDebug assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
pwsh ferramentas/ligar-ajudante.ps1     # uma vez: prepara a tela cheia
```

Na primeira ida ao carro a imagem vem com faixas: o app ainda vai medir o toque da sua central. O passo a passo está em [ADAPTAR.md](ADAPTAR.md#a-primeira-vez).

A primeira compilação baixa 50 MB da biblioteca de voz. O GPS precisa dos mapas da sua região: [docs/GPS.md](docs/GPS.md). Sem eles, o resto funciona.

## Antes de usar

- **Teste sempre com o carro parado.** Dirigindo, a atenção é da rua: o painel não substitui a placa, e os radares e limites podem estar errados ou faltar.
- **A tela cheia usa a depuração USB**, que dá acesso amplo ao celular a quem tiver a chave autorizada. O app a liga com o cabo e a desliga depois, mas entenda o que ela é antes de ativar.
- Não há garantia. Você usa por sua conta.
- Não coloque arquivos de atualização na central por causa deste projeto: ele não precisa disso, e isso pode inutilizá-la.

## Licença

Código sob [MIT](LICENSE): use, mude e distribua, mantendo o crédito. Imagens, fontes, voz e mapas têm licença própria: [LICENCAS.md](LICENCAS.md).

O formato das mensagens do cabo foi entendido a partir do trabalho publicado em [SANDROMIRROR](https://github.com/heitorsousa-gif/SANDROMIRROR). O código daqui é próprio.
