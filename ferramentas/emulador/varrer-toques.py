"""Toca em todo botão de cada tela do painel, na central simulada, e diz quais falham. Precisa da cópia de montar-copia.sh.

    python varrer-toques.py [TELA ...]     sem telas, todas as do painel; ATUAL usa a que está aberta

Cada botão só anota que foi tocado, sem fazer nada. O toque passa pela tela do celular, como o da central, e dura 1,2 s, para
pegar botão refeito debaixo do dedo. Também aponta botão coberto, cortado, pequeno, sob o botão da central ou sob a barra do Android."""
import os, subprocess, sys, time

ADB = os.path.expandvars(r'%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe')
K = 'br.painelcentral'
CENTRAL = (25, 437, 102, 103)
BARRA = 52
TELAS = 'INICIO PLAYER DIVIDIDA MENSAGENS GPS AJUSTES TEMAS CARRO TAMANHOS BRILHO DIAGNOSTICO BLUETOOTH AJUSTES_GPS'.split()


def sh(c):
    return subprocess.run([ADB, '-s', 'emulator-5580', 'shell', c], capture_output=True, timeout=60, stdin=subprocess.DEVNULL).stdout.decode('utf-8', 'replace')


def lista():
    saida = []
    for l in sh(f'run-as {K} cat files/toques.txt').splitlines():
        p = l.split('|')
        if p[0] == 'TEXTO':
            print(f'  {p[1]}: {p[2]}')
        if p[0] in ('FORA', 'TEXTO'):
            continue
        x, y, w, h = map(int, p[1].split(','))
        saida.append(dict(x=x, y=y, w=w, h=h, meus=int(p[2]), pct=int(p[3]), tipo=p[4], nome=p[5]))
    return saida


def cruza(b, z):
    lx = min(b['x'] + b['w'], z[0] + z[2]) - max(b['x'], z[0])
    ly = min(b['y'] + b['h'], z[1] + z[3]) - max(b['y'], z[1])
    return max(0, lx) * max(0, ly) / max(1, b['w'] * b['h'])


def varrer(tela):
    sh(f'run-as {K} sh -c "touch files/toques; rm -f files/tocados.txt files/toques.txt"')
    if tela != 'ATUAL':
        sh(f'run-as {K} sh -c "echo {tela} > files/vista"')
    time.sleep(2.5 if tela != 'ATUAL' else 1)
    botoes = lista()
    # O dedo vai no meio; quando o meio é de outra peça por cima, a contagem abaixo já aponta.
    ordem = [b for b in botoes if b['tipo'] not in ('SeekBar', 'desligado')]
    toques = '; '.join(
        f"input swipe {int((b['x'] + b['w'] / 2) * 2.4)} {int((b['y'] + b['h'] / 2) * 1.8)} {int((b['x'] + b['w'] / 2) * 2.4)} {int((b['y'] + b['h'] / 2) * 1.8)} 1200; sleep 0.15; echo '#{i}' >> files/tocados.txt"
        for i, b in enumerate(ordem))
    recebidos, atual = {}, []
    for parte in range(0, len(ordem), 12):
        pedaco = toques.split('; input ')
        pedaco = [pedaco[0]] + ['input ' + p for p in pedaco[1:]]
        # O input precisa do usuário do adb, e o arquivo é do app: a marca vai por run-as.
        sh('; '.join(pedaco[parte:parte + 12]).replace("echo '#", f"run-as {K} sh -c 'echo \"#").replace("' >> files/tocados.txt", "\" >> files/tocados.txt'"))
    for l in sh(f'run-as {K} cat files/tocados.txt').splitlines():
        if l.startswith('#'):
            recebidos[int(l[1:])] = atual
            atual = []
        else:
            atual.append(l)
    print(f'== {tela}: {len(botoes)} botões', flush=True)
    for i, b in enumerate(botoes):
        faltas = []
        if b in ordem:
            veio = recebidos.get(ordem.index(b), [])
            if veio != [b['nome']]:
                faltas.append(f'TOQUE deu {veio}')
        if b['meus'] < 25:
            faltas.append(f"coberto em {25 - b['meus']} de 25 pontos")
        if b['pct'] < 95:
            faltas.append(f"cortado, {b['pct']}% à vista")
        if min(b['w'], b['h']) < 60:
            faltas.append('pequeno')
        if cruza(b, CENTRAL) > .05:
            faltas.append(f'{cruza(b, CENTRAL):.0%} sob o botão da central')
        if cruza(b, (0, 0, 1000, BARRA)) > .5:
            faltas.append(f'{cruza(b, (0, 0, 1000, BARRA)):.0%} na faixa da barra do Android')
        if faltas or '-v' in sys.argv:
            print(f"  {b['nome'] or b['tipo']} [{b['x']},{b['y']} {b['w']}x{b['h']}]: {'; '.join(faltas) or 'ok'}", flush=True)


if __name__ == '__main__':
    for t in [a for a in sys.argv[1:] if a != '-v'] or TELAS:
        varrer(t)
    sh(f'run-as {K} rm -f files/toques')
