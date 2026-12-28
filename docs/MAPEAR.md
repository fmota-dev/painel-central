# Mapear a sua central com uma IA

O Hi-Link é o caso da central em que este projeto nasceu. A sua pode usar outro app e conversar de outro jeito. O que se repete é a ideia: **a central recebe imagem do celular, e o toque volta**. Descoberto como a sua faz isso, o resto do projeto (painel, GPS, música, mensagens) tende a servir, porque só uma parte pequena conhece a central.

Este é o caminho que foi seguido na nossa, generalizado. Só a nossa foi mapeada assim: nas outras, ninguém garante o resultado nem o tempo.

## O que é da central e o que não é

| Parte | Muda com a central? |
| --- | --- |
| Transporte: `Central.kt` | sim |
| Formato e respostas: `Protocolo.kt`, `Dialogo.kt` | sim |
| Conta do toque: `RegrasToque.kt`, `RegrasCelularLivre.kt`, `TelaPainel.giro` | talvez |
| Tamanho e botões dela: `Medidas.kt` | talvez |
| Tempos de conexão: `RegrasCabo.kt` | talvez |
| Todo o resto | em princípio, não |

## 1. Descobrir como a sua recebe imagem

Fotografe a tela de versão, a de conexão com o celular e a página do manual que fala de espelhamento. Anote o nome do app que ela pede, se ela usa cabo ou Wi-Fi, e se exige depuração USB.

| A sua… | Pista | Caminho |
| --- | --- | --- |
| espelha pelo cabo, com um app | o Android pergunta se abre um app "para este acessório USB" | acessório USB (AOA), como a nossa: siga daqui |
| espelha pelo cabo e pede **depuração USB** | a central age como um computador com `adb` | a central é quem comanda: outro transporte, a construir. O painel pode aparecer na tela do celular enquanto ela a espelha |
| espelha por **Wi-Fi** | Miracast, "transmitir tela" ou um app próprio | outro transporte, a construir |
| é **Android** por dentro | tem loja, ou instala APK | talvez nem precise de cabo: dá para levar o painel para rodar nela. As telas podem ser aproveitadas; a parte do cabo e do ajudante, não |
| tem **Android Auto ou CarPlay** | mostra só apps permitidos | regras e protocolo próprios. As ideias e as telas servem de base para outro projeto |
| só tem Bluetooth e USB de música | nenhuma opção de espelhar | não achamos caminho para mandar imagem. Mudar o sistema dela é outro projeto, com risco de perdê-la |

iPhone: o código é Android. O mapeamento da central vale igual, mas o app seria outro.

## 2. Pesquisar a família

Muitas centrais de marcas diferentes são a mesma por dentro. Dê à IA as fotos e peça:

```text
Esta é a minha central: <marca, modelo, versão do software, placa>. O app que ela pede é <nome>.
Pesquise centrais da mesma família, manuais e projetos abertos que falem do protocolo dela.
Separe fato com fonte de suposição e não invente. Não proponha gravar nada na central.
```

Olhe a licença do que achar: sem licença, serve para entender, não para copiar.

## 3. Observar uma conexão que funciona

Com o app original funcionando, o celular **no Wi-Fi com o PC** (o cabo está na central) e o carro parado:

```bash
python ferramentas/diagnosticar.py -s ip:porta --pacote <pacote do app original>
adb -s ip:porta shell dumpsys usb        # quem é o acessório
adb -s ip:porta shell dumpsys input      # a tela de toque que surgiu
adb -s ip:porta logcat -v time > conexao.txt
```

O que procurar: fabricante e modelo do acessório; se surgiu um aparelho de toque, e com que faixa; o tamanho do vídeo que o app abriu; quanto tempo passa entre o cabo e a imagem. O `logcat` traz dados pessoais: leia antes de passar a uma IA e não publique.

## 4. Fazer a central falar com o nosso app

1. Ponha a identidade dela em `res/xml/central.xml` e em `Central.ehCentral`.
2. Instale, ligue o cabo e escolha o Painel Central.
3. Leia o registro. `Leitura não reconhecida: …` traz os primeiros bytes; `Comando sem tratamento: …` mostra comando novo. Bateu com `docs/CENTRAL.md`? É o mesmo protocolo, e falta pouco.
4. Não bateu, peça:

```text
Estes são os primeiros bytes que a minha central manda, de três conexões: <bytes>.
Compare com docs/CENTRAL.md e Protocolo.kt. Procure tamanho, comando, contador e bytes que se
repetem. Diga o que é certo e o que é hipótese, e proponha um teste por hipótese.
Escreva em ProtocoloTest um teste com esses bytes antes de mudar o código.
```

Não chegou byte nenhum? Algumas centrais esperam o celular falar primeiro, ou usam outro transporte: volte à etapa 1.

## 5. Uma vitória por vez

Cada passo só depende do anterior. Na nossa, foi nesta ordem:

1. A central conecta e o app responde.
2. Aparece **qualquer** imagem.
3. A imagem fica limpa e não trava.
4. O toque cai no lugar certo, com o celular nas duas posições.
5. Tirar e pôr o cabo funciona dez vezes seguidas.
6. Só então tela cheia, celular livre e o resto.

Mude uma coisa por ida ao carro, anote a hora e traga o registro. Uma imagem ou um vídeo da tela da central ajuda a IA a ver o que você vê.

## 6. Escrever o que descobriu

Guarde numa ficha, para a IA da próxima conversa não recomeçar do zero:

```markdown
# Central: <marca, modelo, versão, placa>
- App original: 
- Transporte (AOA, adb, Wi-Fi): 
- Fabricante e modelo do acessório: 
- Primeiros bytes de cada lado: 
- Tamanho e taxa que ela pede: 
- Toque: aparelho, faixa, pontos ou fração, giro: 
- O que ela desenha sobre a imagem: 
- Tempos: ligar, conectar, cair: 
- Provado no carro: 
- Só suposto: 
```

Copie o comportamento para a central simulada (`ferramentas/emulador`): a maior parte do trabalho passa a acontecer longe do carro. E, se puder, mande a ficha numa issue: ela encurta o caminho de quem tiver a mesma.

## Limites

- Não grave firmware nem ponha pendrive com arquivos de sistema. Observar não estraga a central; gravar pode.
- Observe só a sua central e o seu celular.
- Teste com o carro parado.
