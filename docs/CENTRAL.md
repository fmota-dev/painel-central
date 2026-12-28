# A central e o protocolo do cabo

O que foi lido, medido e suposto. **[I]** marca inferência.

## A central testada

Multimídia Cinoy de 7 polegadas, família "7010B". Na tela de versão: software `V7.5BT-FK-TP`, placa `SK-848V6.9-L-C200S`, controlador `6905-V04.59`.

- Não é Android nem Linux: roda um sistema proprietário pequeno (Melis/ePDK **[I]**), num chip Allwinner F1C200s com 64 MB de memória **[I]**. Nenhum app instala nela.
- O que ela sabe fazer é decodificar vídeo H.264 vindo do cabo e devolver o toque. É o que este projeto usa.
- Outras centrais da família aparecem com marcas diferentes. O dump público [leksarodic/zdc](https://github.com/leksarodic/zdc) é de uma parente mais antiga e serve de indício, não de prova.
- **Não use** pendrive ou cartão com `ePDKv100.img` ou `hsn_6905.bfu`: podem disparar uma atualização da central.

## Como o cabo funciona

- Modo Android Open Accessory (AOA). A central se apresenta como `AMirroring` / `com.mirror.hsn`. Não depende da depuração USB.
- **Imagem:** H.264 do celular para a central.
- **Toque:** a central aparece no celular como uma tela de toque USB. Não passa pelo protocolo abaixo.
- **Som:** não vai pelo cabo. Usa o Bluetooth.

## Mensagens

Código: `Protocolo.kt` (formato) e `Dialogo.kt` (respostas), os dois com teste.

- Batimento: a central manda `00 00 00 00` a cada 500 ms; o celular devolve igual.
- Cabeçalho, em little-endian: `tamanho(4) comando(4, letras invertidas) seq(4) resposta(4) chave(4) campos…`
- Mínimo de 64 bytes. Os bytes 4 a 63 passam por XOR com a chave, que fica aberta nos bytes 16 a 19.

| Comando | Sentido | Campos |
| --- | --- | --- |
| `SYNC` | a central pede, o celular responde | resposta `i32 = 2` |
| `STAR` | a central pede vídeo | `i16 larg, i16 alt, i32 bitrate` |
| `STAR` | resposta do celular | `i16 larg, i16 alt, i32 bitrate, i16 lado maior, i16 lado menor, i32 0, i32 0` |
| `VDAT` | o celular manda | `i32 tempo, i32 rotação, i32 tamanho, H.264` (o primeiro leva SPS e PPS) |
| `VCTL` | a central manda | `1` pausa, `0` retoma |
| `LIVE` | a central manda, o celular responde | resposta `i16 = 0` |
| `SLCK` | estado da tela | não detalhado |

## Medido no carro

- Pede 1000x600 a 12 Mbps. O app manda 6 Mbps e até 30 quadros por segundo; picos de 39 já a engasgaram.
- Manda o toque como **fração** da imagem (faixa de 1024x1024), e não em pontos.
- Gira o toque pela posição do celular informada em cada `VDAT`. Informar 0 grau com a imagem deitada erra o toque.
- Responder ao `STAR` em mais de 1,1 s coincidiu com imagem sem toque nenhum, cinco de cinco vezes **[I]**. O app responde em até 0,7 s.
- Pode parar de receber sem derrubar o cabo: por isso há limite de espera e retomada.
- Precisa de imagem completa com frequência: tela parada quase não gera quadros, e um defeito na imagem ficava por mais de 8 s. O app garante uma completa a cada 1,2 s.
- O Android ainda a mostra por um instante depois da queda, e a conexão aberta ali nasce morta. O app espera 2 s ou um aviso de cabo novo.
- Conectada enquanto ainda liga, às vezes aceita a imagem e não a mostra. Sinal: `SYNC` em menos de 0,8 s e paradas nos primeiros segundos. O app refaz a ligação USB sozinho (`InicioDaCentral`), o que ainda não foi visto funcionar no carro; recolocar o cabo resolve.

## O botão dela sobre a imagem

No canto de baixo à esquerda, a central desenha um botão próprio: o toque ali abre uma casa e duas setas e não chega ao celular. Não achamos como desligá-lo. Em 1000x600 ele ocupa cerca de x 25 a 127 e y 437 a 540 (`Medidas.BOTAO_DA_CENTRAL`), e o painel não põe botão ali.

## Ligação

Com "Chamadas telefônicas" ligada no Bluetooth da central, ela toma a tela na ligação e pausa o vídeo. Para atender pelo painel, desligue essa opção para o aparelho do carro, nos ajustes de Bluetooth do celular, e deixe só o áudio de mídia.
