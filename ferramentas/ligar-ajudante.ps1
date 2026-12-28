# Prepara o celular para a tela cheia (tela virtual): libera a captura e as ligações e abre a depuração local, por onde o app liga o
# ajudante. Repetir só se o app não conseguir ligar pelo aviso da tela inicial.
#   .\ferramentas\ligar-ajudante.ps1                          celular no cabo do PC
#   .\ferramentas\ligar-ajudante.ps1 -Endereco ip:porta   depuração sem fio
#   .\ferramentas\ligar-ajudante.ps1 -Desligar
param([string]$Endereco, [string]$Aparelho, [switch]$Desligar)

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
if (-not (Test-Path $adb)) { throw "adb não encontrado em $adb" }
if ($Endereco) {
    & $adb connect $Endereco
    $Aparelho = $Endereco
}
$alvo = if ($Aparelho) { @('-s', $Aparelho) } else { @() }

if ((& $adb @alvo get-state 2>$null) -ne 'device') { throw 'Celular não encontrado. Confira `adb devices`: ele precisa aparecer como "device", e com mais de um é preciso dizer qual (-Aparelho).' }
if (-not (& $adb @alvo shell pm path br.painelcentral)) { throw 'O Painel Central não está instalado neste celular. Instale o APK primeiro.' }

$parar = "pkill -f '^painel-ajudante'"
if ($Desligar) {
    & $adb @alvo shell $parar
    & $adb @alvo shell appops set br.painelcentral PROJECT_MEDIA default
    & $adb @alvo shell appops set br.painelcentral MANAGE_ONGOING_CALLS default
    & $adb @alvo shell appops set br.painelcentral 10008 ignore 2>$null
    foreach ($permissao in 'DUMP', 'WRITE_SECURE_SETTINGS', 'PACKAGE_USAGE_STATS') { & $adb @alvo shell pm revoke br.painelcentral "android.permission.$permissao" }
    & $adb @alvo usb
    'Ajudante desligado, porta 5555 fechada, permissões retiradas e captura e ligações de volta ao normal.'
    exit 0
}

# Sem o ajudante a imagem vem da captura, que pede autorização a cada cabo; isto a libera de vez.
# Para voltar a perguntar: adb shell appops set br.painelcentral PROJECT_MEDIA default
& $adb @alvo shell appops set br.painelcentral PROJECT_MEDIA allow
if ($LASTEXITCODE -ne 0) { Write-Warning 'O celular não aceitou liberar a captura; o aviso vai continuar.' }

# Para medir como a central manda o toque, esconder os botões do Android e ligar a depuração com o cabo. Sem elas não há tela
# cheia. Desinstalar o app as tira; atualizar, não.
foreach ($permissao in 'DUMP', 'WRITE_SECURE_SETTINGS', 'PACKAGE_USAGE_STATS') {
    & $adb @alvo shell pm grant br.painelcentral "android.permission.$permissao"
    if ($LASTEXITCODE -ne 0) { Write-Warning "O celular não aceitou a permissão $permissao; a tela cheia não vai funcionar. No Xiaomi, ligue 'Depuração USB (Configurações de segurança)' e rode de novo." }
}

# Para a central mostrar, atender e desligar ligações.
& $adb @alvo shell appops set br.painelcentral MANAGE_ONGOING_CALLS allow
if ($LASTEXITCODE -ne 0) { Write-Warning 'O celular não aceitou liberar as ligações (exige o Android 12); a central não vai mostrá-las.' }

# Só no Xiaomi: sem o início automático, a MIUI não deixa o app acordar depois de o celular reiniciar e reabrir a porta sozinho.
& $adb @alvo shell appops set br.painelcentral 10008 allow 2>$null
if ($LASTEXITCODE -ne 0) { 'Início automático não liberado (não é Xiaomi, ou ele recusou): depois de reiniciar, abra o app uma vez no Wi-Fi.' }

# Deixa a depuração atender também por dentro do celular, para o app religar o ajudante sozinho. Vale até reiniciar;
# depois disso o app a reabre no Wi-Fi. A porta fica visível na rede, mas só aceita chaves autorizadas na tela.
& $adb @alvo tcpip 5555
if ($Endereco) {
    $Aparelho = ($Endereco -replace ':\d+$', '') + ':5555'
    $alvo = @('-s', $Aparelho)
    foreach ($vez in 1..10) {
        Start-Sleep -Milliseconds 700
        if ((& $adb connect $Aparelho) -match '^(already )?connected') { break }
    }
} else {
    Start-Sleep -Seconds 1
    & $adb @alvo wait-for-device
}

# Quem liga o ajudante é o app: assim a primeira vez passa pela pergunta que autoriza a chave dele.
& $adb @alvo shell $parar
'Pronto. Mantenha a depuração USB ligada no celular.'
'No Painel Central, sem o cabo da central, abra Ajustes e toque em Tela cheia até aparecer "Ligada".'
'O cartão não existe ainda? Ele só aparece depois de um toque no painel pela central, com o carro parado (ADAPTAR.md, "A primeira vez").'
'Na primeira vez, aceite a pergunta do Android marcando "Sempre permitir".'
