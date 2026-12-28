"""Junta, em texto, os fatos do celular e da central de que alguém precisa para adaptar o projeto. Só lê; não muda nada no celular.

Uso: python ferramentas/diagnosticar.py [-s ip:porta] [--adb caminho] [--pacote br.painelcentral]
Melhor logo depois de usar o cabo na central: o Android guarda por um tempo o que ela fez, mesmo já desligada do celular.
Com o celular preso à central, o PC só o alcança pelo Wi-Fi (adb sem fio).

Não saem número de série, endereço de rede ou Bluetooth, nome de aparelho pareado, conta nem lista de apps. Mesmo assim, leia antes de colar.
"""
import argparse, os, re, shutil, subprocess, sys

sys.stdout.reconfigure(encoding="utf-8")
p = argparse.ArgumentParser()
p.add_argument("-s", dest="aparelho")
p.add_argument("--adb")
p.add_argument("--pacote", default="br.painelcentral")
op = p.parse_args()
if not re.fullmatch(r"[\w.]+", op.pacote):
    sys.exit("Pacote inválido")
# O adb.exe do SDK no Windows; ANDROID_HOME nos outros.
pastas = [os.path.join(b, "platform-tools", "adb") for b in (os.environ.get("ANDROID_HOME"), os.path.join(os.environ.get("LOCALAPPDATA", ""), "Android", "Sdk")) if b]
adb = op.adb or shutil.which("adb") or next((c for a in pastas for c in (a, a + ".exe") if os.path.exists(c)), None)
if not adb:
    sys.exit("adb não encontrado: passe --adb <caminho>")
alvo = [adb] + (["-s", op.aparelho] if op.aparelho else [])


def ler(comando):
    try:
        r = subprocess.run(alvo + ["shell", comando], capture_output=True, stdin=subprocess.DEVNULL, timeout=30)
    except subprocess.TimeoutExpired:
        return ""
    return r.stdout.decode("utf-8", "replace").replace("\r", "")


def limpo(t):
    t = re.sub(r"(?i)\b([0-9a-f]{2}:){5}[0-9a-f]{2}\b", "[endereço]", t)
    return re.sub(r"\b\d{1,3}(\.\d{1,3}){3}\b", "[ip]", t)


def diz(nome, valor):
    print(f"- {nome}: {limpo(str(valor)).strip() or 'não consegui ler'}")


if ler("echo ok").strip() != "ok":
    sys.exit("O celular não respondeu. Confira `adb devices` e, com mais de um, use -s. O painel desliga a depuração 2 min depois de o cabo sair: religue-a.")

prop = lambda n: ler(f"getprop {n}").strip()
print("# Celular")
diz("Modelo", f"{prop('ro.product.manufacturer')} {prop('ro.product.model')}")
diz("Android", f"{prop('ro.build.version.release')} (API {prop('ro.build.version.sdk')})")
miui = prop("ro.miui.ui.version.name")
diz("Sistema do fabricante", miui and f"MIUI/HyperOS {miui}" or prop("ro.build.version.oneui") or "nenhum reconhecido")
diz("Processador", prop("ro.product.cpu.abilist"))
diz("Tela", " / ".join(ler("wm size; wm density").strip().split("\n")))
lista = ler("cat /sys/class/input/event*/device/name >/dev/null 2>&1; ls /dev/input 2>&1; id")
diz("O adb lê os aparelhos de entrada (celular livre)", "sim" if "(input)" in lista and "event" in lista else "não")
print("\n# Central, pelo que o Android anotou do cabo")
usb = ler("dumpsys usb")
# Só o acessório ligado agora: no resto do texto há nomes parecidos, que são dos apps instalados, e não da central.
ligado = re.search(r"current_accessory=\{(.*?)\n\s*\}", usb, re.S)
nomes = re.findall(r"(?m)^\s*((?:manufacturer|model|version)=.*?)\s*$", ligado[1]) if ligado else []
diz("Fabricante e modelo que ela informa", " | ".join(nomes) or "só aparece com o cabo ligado nela; ou na linha \"USB aberto\" do registro, abaixo")
eventos = [l.strip() for l in usb.split("\n") if re.match(r"\s*\d\d-\d\d \d\d:\d\d:\d\d", l)]
diz("Entrou em modo acessório (AOA)", f"sim, {sum('ACCESSORY=START' in e for e in eventos)} vezes no histórico" if any("ACCESSORY=START" in e or "ACCESSORY_HANDSHAKE" in e for e in eventos) else "não aparece no histórico")
toques = [e for e in eventos if "usb_accessory" in e and "ACTION=add" in e and "input/event" in e]
diz("Criou uma tela de toque pelo cabo", f"sim, {len(toques)} vezes" if toques else "não aparece no histórico")
motoristas = sorted({m for e in eventos for m in re.findall(r"DRIVER=(hid-[\w-]+)", e)})
diz("Tipo de toque", ", ".join(motoristas) + (" (vários dedos)" if "hid-multitouch" in motoristas else "") if motoristas else "desconhecido")
print("\n# Aparelhos de toque ligados agora")
achou = False
for bloco in re.split(r"\n(?=    -?\d+: )", ler("dumpsys input").split("Input Reader State")[0]):
    classes = re.search(r"Classes: (.*)", bloco)
    if not classes or "TOUCH" not in classes[1]:
        continue
    achou = True
    bus = re.search(r"bus=(0x\w+)", bloco)
    tipo = {"0x0003": "USB", "0x0005": "Bluetooth"}.get(bus[1] if bus else "", "interno ou outro")
    print(f"- {tipo}: {classes[1].strip()}")
if not achou:
    print("- nenhum")
print("\n# App")
if f"package:{op.pacote}" not in ler(f"pm list packages {op.pacote}").split("\n"):
    print("- não instalado")
else:
    diz("Versão", (re.search(r"versionName=(\S+)", ler(f"dumpsys package {op.pacote}")) or [0, ""])[1])
    diz("Ajudante da tela cheia ligado", "sim" if ler("pgrep -f '^painel-ajudante'").strip() else "não")
    # Só as linhas do cabo e do toque: o resto do registro fica no celular.
    util = re.compile(r"USB|SYNC|STAR|Tela informada|Toque da central: faixa|Vídeo iniciado|parou de receber|Leitura não reconhecida|Comando sem tratamento|Celular livre|Tela cheia|Ajudante")
    linhas = [l for l in ler(f"run-as {op.pacote} cat files/registro.txt").split("\n") if util.search(l)]
    print(f"- Últimas linhas do registro sobre o cabo ({len(linhas)}):")
    for l in linhas[-40:]:
        print("  " + limpo(l)[:220])
