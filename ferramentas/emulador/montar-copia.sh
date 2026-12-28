#!/usr/bin/env bash
# Monta, fora do projeto, uma cópia do app com a central simulada, para testar no emulador sem o carro.
# Uso: ferramentas/emulador/montar-copia.sh   (destino em $SIM; padrão: painel-simulado na pasta temporária)
set -euo pipefail
cd "$(dirname "$0")/../.."
SIM=${SIM:-${TMPDIR:-/tmp}/painel-simulado}
mkdir -p "$SIM/app"
[ -f local.properties ] && [ -d app/libs ] || { echo "Compile o projeto uma vez antes: ./gradlew assembleDebug"; exit 1; }
cp -r gradle gradlew gradlew.bat gradle.properties settings.gradle.kts build.gradle.kts local.properties "$SIM/"
rm -rf "$SIM/app/src"
cp -r app/src "$SIM/app/src"
cp app/build.gradle.kts "$SIM/app/"
rm -rf "$SIM/app/libs"
cp -r app/libs "$SIM/app/libs"
python ferramentas/emulador/simular.py "$(cygpath -m "$SIM" 2>/dev/null || echo "$SIM")"
cd "$SIM"
JAVA_HOME=${JAVA_HOME:-~/.jdks/temurin-21} ./gradlew assembleDebug -Pemulador --console=plain | grep -E "BUILD|^e:"
echo "APK: $SIM/app/build/outputs/apk/debug/app-debug.apk"
