"""Grava no PC as frases do GPS sem nome de rua, com a mesma voz do celular (sherpa-onnx 1.13.8, Kokoro, voz 44).
Uso: python gravar-frases.py <pasta kokoro> <pasta assets/voz>   (só grava as que faltam; precisa do ffmpeg)
A lista frases.txt sai do teste do app: GRAVAR_LISTA=1 ./gradlew testDebugUnitTest"""
import hashlib, pathlib, subprocess, sys, tempfile
import sherpa_onnx as so
k, saida = map(pathlib.Path, sys.argv[1:3])
frases = (saida / "frases.txt").read_text(encoding="utf-8").splitlines()
nome = lambda f: hashlib.sha256(f.encode()).hexdigest()[:24] + ".ogg"
certos = {nome(f) for f in frases}
for velho in saida.glob("*.ogg"):
    if velho.name not in certos: velho.unlink()
tts = so.OfflineTts(so.OfflineTtsConfig(model=so.OfflineTtsModelConfig(kokoro=so.OfflineTtsKokoroModelConfig(
    model=str(k / "model.int8.onnx"), voices=str(k / "voices.bin"), tokens=str(k / "tokens.txt"),
    data_dir=str(k / "espeak-ng-data"), lang="pt-br"), num_threads=3)))
for n, f in enumerate(frases, 1):
    alvo = saida / nome(f)
    if alvo.exists(): continue
    a = tts.generate(f, sid=44)
    with tempfile.TemporaryDirectory() as t:
        w = str(pathlib.Path(t) / "f.wav"); so.write_wave(w, a.samples, a.sample_rate)
        subprocess.run(["ffmpeg", "-v", "error", "-i", w, "-c:a", "libopus", "-b:a", "40k", str(alvo)], check=True)
    print(n, len(frases), f, flush=True)
