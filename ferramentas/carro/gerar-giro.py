"""As imagens do carro girando, para app/src/main/assets/carro. Precisa do civic.glb em ferramentas/carro/modelo (ver LEIAME.md), Pillow e numpy.
Uso: python gerar-giro.py <pasta temporária>   e abrir http://127.0.0.1:8766/giro.html num navegador; ele avisa quando acaba.
     python gerar-giro.py <pasta temporária> --montar   só refaz os arquivos com as imagens que já estão na pasta.

Cada posição vira dois arquivos: NN.webp, o carro inteiro com a lataria em cinza, e NNp.webp, só a lataria: no vermelho, quanto da cor
entra; no verde, o brilho que se soma a ela (RegrasGiro.matriz faz a conta)."""
import http.server, pathlib, sys, threading
from concurrent.futures import ProcessPoolExecutor
import numpy as np
from PIL import Image

RAIZ = pathlib.Path(__file__).resolve().parents[2]
SAIDA, TMP = RAIZ / "app/src/main/assets/carro", pathlib.Path(sys.argv[1])
TAMANHO = (912, 456)
TMP.mkdir(parents=True, exist_ok=True)


def ler(nome):
    return np.asarray(Image.open(TMP / f"{nome}.png").convert("RGBA")).astype(np.float32) / 255


def gravar(a, nome, qualidade):
    Image.fromarray((a.clip(0, 1) * 255 + 0.5).astype(np.uint8), "RGBA").save(SAIDA / f"{nome}.webp", quality=qualidade, method=4)


def esfumar(a):
    """A sombra do chão passa da imagem: some aos poucos embaixo e dos lados, sem linha reta."""
    linhas, colunas = np.arange(TAMANHO[1]), np.arange(TAMANHO[0])
    embaixo = ((TAMANHO[1] - 1 - linhas) / 17).clip(0, 1)
    lados = (np.minimum(colunas, TAMANHO[0] - 1 - colunas) / 45).clip(0, 1)
    a[..., 3] *= embaixo[:, None] * lados[None, :]
    return a


def posicao(n):
    """Grava os dois arquivos da posição e devolve o que ela diz do tom do dourado."""
    carro, claro, escuro = ler(f"{n}-carro"), ler(f"{n}-claro"), ler(f"{n}-escuro")
    brilho = escuro[..., :3].mean(-1)
    cor = claro[..., :3].mean(-1) - brilho
    gravar(esfumar(carro), n, 84)
    gravar(np.stack([cor, brilho, np.zeros_like(cor), claro[..., 3]], -1), n + "p", 84)
    if not (TMP / f"{n}-ouro.png").exists(): return None
    ouro, m = ler(f"{n}-ouro"), (claro[..., 3] > 0.99) & (cor > 0.3) & (brilho < 0.3)
    return np.median((ouro[..., :3][m] - brilho[m][:, None]) / cor[m][:, None], 0)


def montar():
    SAIDA.mkdir(parents=True, exist_ok=True)
    with ProcessPoolExecutor(6) as varios:
        tons = [t for t in varios.map(posicao, [p.name[:2] for p in sorted(TMP.glob("*-carro.png"))]) if t is not None]
    if (TMP / "freio.png").exists(): gravar(ler("freio"), "freio", 90)
    print("dourado que repete o do protótipo: #" + "".join(f"{round(float(t) * 255):02X}" for t in np.median(tons, 0)))
    print(len(list(SAIDA.glob("*.webp"))), "arquivos,", sum(f.stat().st_size for f in SAIDA.glob("*.webp")) // 1024, "KB")
    if (TMP / "medida.json").exists(): print("lanternas, em fração da imagem:", (TMP / "medida.json").read_text())


class Servidor(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a): super().__init__(*a, directory=str(RAIZ / "ferramentas/carro/modelo"))
    def log_message(self, *a): pass
    def do_PUT(self):
        corpo = self.rfile.read(int(self.headers["Content-Length"]))
        nome = self.path.rsplit("/", 1)[-1]
        if not nome.replace("-", "").isalnum(): return self.send_error(400)
        (TMP / ("medida.json" if nome == "fim" else nome + ".png")).write_bytes(corpo)
        self.send_response(204); self.end_headers()
        if nome == "fim": threading.Thread(target=self.server.shutdown).start()


if __name__ == "__main__":
    if "--montar" not in sys.argv:
        print("abra http://127.0.0.1:8766/giro.html", flush=True)
        http.server.ThreadingHTTPServer(("127.0.0.1", 8766), Servidor).serve_forever()
    montar()
