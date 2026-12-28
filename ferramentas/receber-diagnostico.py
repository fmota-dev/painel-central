"""Recebe o diagnóstico ao vivo do app e acrescenta a um arquivo.

Uso: py receber-diagnostico.py <porta> <arquivo da chave> <arquivo de saída>
Escuta só neste PC; quem publica é o túnel. Aceita apenas POST em /<chave>, com texto, e em /<chave>/imagem, com um
JPEG da imagem da central, guardado na pasta "<arquivo de saída>-imagens". Ficam as últimas MAXIMO_IMAGENS.
As imagens mostram o mapa, e portanto onde o carro está: apagar a pasta ao fim do teste.
"""
import datetime
import hmac
import os
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

LIMITE = 64 * 1024
LIMITE_IMAGEM = 400 * 1024
MAXIMO_IMAGENS = 1000
porta, arquivo_chave, saida = int(sys.argv[1]), sys.argv[2], sys.argv[3]
chave = open(arquivo_chave, encoding="utf-8").read().strip()
pasta = saida + "-imagens"


def guardar(jpeg):
    os.makedirs(pasta, exist_ok=True)
    nome = datetime.datetime.now().strftime("%Y%m%d-%H%M%S-%f") + ".jpg"
    with open(os.path.join(pasta, nome), "wb") as f:
        f.write(jpeg)
    for velha in sorted(n for n in os.listdir(pasta) if n.endswith(".jpg"))[:-MAXIMO_IMAGENS]:
        os.remove(os.path.join(pasta, velha))


class Receptor(BaseHTTPRequestHandler):
    timeout = 15

    def do_POST(self):
        tamanho = self.headers.get("Content-Length", "")
        tamanho = int(tamanho) if tamanho.isascii() and tamanho.isdigit() else 0
        texto_certo = hmac.compare_digest(self.path.encode(), f"/{chave}".encode())
        imagem_certa = hmac.compare_digest(self.path.encode(), f"/{chave}/imagem".encode())
        limite = LIMITE if texto_certo else LIMITE_IMAGEM if imagem_certa else 0
        if not 0 < tamanho <= limite:
            self.send_error(404)
            return
        dados = self.rfile.read(tamanho)
        if imagem_certa:
            if len(dados) != tamanho or not dados.startswith(b"\xff\xd8\xff"):
                self.send_error(404)
                return
            guardar(dados)
            self.send_response(204)
            self.end_headers()
            return
        texto = dados.decode("utf-8", "replace")
        linhas = ("".join(c for c in linha if c.isprintable()) for linha in texto.splitlines())
        with open(saida, "a", encoding="utf-8", newline="\n") as f:
            f.write("".join(linha + "\n" for linha in linhas))
        self.send_response(204)
        self.end_headers()

    def log_message(self, *_):
        pass


ThreadingHTTPServer(("127.0.0.1", porta), Receptor).serve_forever()
