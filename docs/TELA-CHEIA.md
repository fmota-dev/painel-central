# Tela cheia, toque e celular livre

O problema: a imagem da central é 5:3, a do celular é bem mais larga, e o toque dela volta como fração da imagem.

## Os três modos

| Modo | Quando | Como |
| --- | --- | --- |
| Com faixas | sem preparo nenhum | captura a tela do celular e a mostra inteira, com faixas pretas |
| Janela à esquerda | a central manda o toque em **pontos** | manda só os 5:3 da esquerda e abre os apps numa janela ali (`JanelaCheia.kt`) |
| Tela virtual | a central manda o toque como **fração** (o caso da testada) | um ajudante cria uma tela virtual de 1000x600 e põe os apps nela |

O app descobre sozinho qual vale, no primeiro toque de cada conexão (`MedidaToque.kt`).

Mudar o tamanho da tela (`wm size`) foi descartado: o Android centraliza a imagem reduzida, mas o toque USB continua valendo para a tela inteira, e erra.

## O ajudante

Um processo ligado pela depuração (`app_process`), com o usuário do adb. Só ele pode criar uma tela virtual que recebe outros apps e injetar toque nela. A ideia é a mesma do [scrcpy](https://github.com/Genymobile/scrcpy).

- **Quem o liga:** o próprio app, falando com a depuração do celular na porta 5555 (`ClienteAdb.kt`, `Religador.kt`). A chave fica no cofre do Android e é autorizada uma vez na tela.
- **Quem pode falar com ele:** só o uid do app; e o app só aceita ligação do uid do adb.
- **Quando ele morre:** ao reiniciar o celular, ao trocar o modo do USB e ao tirar o cabo. O app o religa.
- **Reiniciou o celular:** a porta 5555 fecha. O app a reabre pela depuração sem fio, só no Wi-Fi.
- A porta 5555 fica visível na rede enquanto o celular não reinicia. Só entra chave autorizada na tela.

## Celular livre

Normalmente o toque da central entra na tela do celular, e o app precisa ficar na frente para repassá-lo. Com o celular livre, o ajudante lê o aparelho de toque da central direto em `/dev/input` e o toma só para si (`EVIOCGRAB`); o Android nem vê o toque.

- Só toma quando há **exatamente um** aparelho externo de toque. Aparelho Bluetooth não conta: o rádio de alguns carros se registra como teclado com toque.
- Se o perder com o cabo ligado, volta a tela que cobre o celular (`CamadaToque.kt`). A regra é nunca deixar o toque da central mexer no app do celular.
- A conta do giro está em `RegrasCelularLivre.kt`. Meça com aparelho **multitoque**: com um dedo só, o Android o trata como mouse, e a conta sai invertida.

## Permissões que o PC dá

`ferramentas/ligar-ajudante.ps1` dá as permissões que medem o toque (`DUMP`, `WRITE_SECURE_SETTINGS`, `PACKAGE_USAGE_STATS`), libera a captura sem perguntar e as ligações, e abre a porta 5555. `adb install` não as apaga; desinstalar, sim. O que cada uma faz está comentado no script.

## Depuração automática

Apps de banco e do governo recusam celular com depuração ligada. Por isso o app a liga quando o cabo da central entra e a desliga, junto com o modo desenvolvedor, 2 min depois de ele sair. O cartão Depuração USB, nos Ajustes, desativa isso. Quem desenvolve sente o efeito: **instale o APK antes de abrir o painel**.
