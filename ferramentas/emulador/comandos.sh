# Atalhos para o emulador na porta 5580. Uso: . ferramentas/emulador/comandos.sh
A="$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe"; a(){ timeout 20 "$A" -s emulator-5580 "$@" </dev/null; }; export MSYS_NO_PATHCONV=1; K=br.painelcentral
foto(){ a exec-out screencap -p > $1.png; }
textos(){ a shell uiautomator dump /sdcard/u.xml >/dev/null; a shell cat /sdcard/u.xml | tr '>' '\n' | grep -E "$1" | grep -oE '(text|content-desc)="[^"]+"|clickable="[a-z]+"|bounds="[^"]*"' | tr '\n' ' '; echo; }
iniciar(){ a shell "am force-stop $K; run-as $K touch files/cabo; am start -W -n $K/.TelaPainel" >/dev/null; sleep 3
 a shell uiautomator dump /sdcard/u.xml >/dev/null; B=$(a shell cat /sdcard/u.xml | tr '>' '\n' | grep -iE 'text="(Start now|Start)"' | grep -oE 'bounds="\[[0-9,]+' | tr -dc '0-9,' | tr ',' ' '); echo "start $B"; set -- $B; a shell input tap $(($1+30)) $(($2+30)); T0=$(date +%s); }
# ultimo quadro do video que a central recebe
quadro(){ a exec-out run-as $K cat files/video.h264 > v.h264; ffmpeg -v error -y -f h264 -i v.h264 -update 1 $1.png 2>/dev/null; ls -la $1.png | awk '{print $5}'; }
topo(){ a shell "dumpsys activity activities | grep -E '^Display #|topResumedActivity='" 2>/dev/null | grep -oE 'Display #[0-9]+|u0 [^ ]*' | tr '\n' ' '; echo; }
t(){ a shell input tap $(($1*24/10)) $(($2*18/10)); }
telas(){ a shell "dumpsys display | grep -c 'mBaseDisplayInfo.*painel-central'"; }
pid(){ a shell "pgrep -f '^painel-ajudante' || echo parado"; }
