# Põe no celular o mapa, as rotas e a voz do GPS (algumas centenas de MB). Atualizar o app não os apaga; desinstalar, sim.
#   .\ferramentas\instalar-gps.ps1                          celular no cabo do PC
#   .\ferramentas\instalar-gps.ps1 -Aparelho ip:porta   depuração sem fio
# Os arquivos vêm de dados-gps\, fora do git; como gerá-los está em docs\GPS.md.
param([string]$Aparelho)
$ErrorActionPreference = 'Stop'

$adb = Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$alvo = if ($Aparelho) { @('-s', $Aparelho) } else { @() }
$origem = Join-Path $PSScriptRoot '..\dados-gps' | Resolve-Path
$base = '/sdcard/Android/data/br.painelcentral/files'
$destino = "$base/gps"

$arquivos = [ordered]@{ 'mapa.pmtiles' = 'mapa.pmtiles'; 'rotas.tar' = 'rotas.tar' }
$voz = Join-Path $origem 'kokoro'
$temVoz = Test-Path $voz
if (-not $temVoz) { 'Sem dados-gps/kokoro: o GPS vai sem dizer nomes de rua.' }
if ($temVoz) { Get-ChildItem $voz -Recurse -File | ForEach-Object {
    $nome = 'kokoro/' + $_.FullName.Substring($voz.Length + 1).Replace('\', '/')
    $arquivos[$nome] = $nome
} }

function Invoke-Adb { & $adb @alvo @args; if ($LASTEXITCODE -ne 0) { throw "adb falhou: $args" } }

# A pasta nasce com o app: criada antes dele, ficaria sem dono e ele não a leria.
if (-not ((& $adb @alvo shell "ls -d $base 2>/dev/null") -match 'files')) { throw 'Abra o Painel Central uma vez no celular e tente de novo.' }
Invoke-Adb shell "rm -rf $destino/dados.json; mkdir -p $destino"

Invoke-Adb push (Join-Path $origem 'mapa.pmtiles') "$destino/mapa.pmtiles"
Invoke-Adb push (Join-Path $origem 'rotas.tar') "$destino/rotas.tar"
# O Android não deixa o push criar pasta em Android/data: elas nascem antes.
$pastas = $arquivos.Keys | Where-Object { $_ -like '*/*' } | ForEach-Object { "$destino/" + $_.Substring(0, $_.LastIndexOf('/')) } | Sort-Object -Unique
if ($temVoz) {
    Invoke-Adb shell "mkdir -p '$($pastas -join "' '")'"
    Invoke-Adb push $voz "$destino/"
}

# A lista vai por último: sem ela, uma cópia pela metade não abre o GPS.
$tamanhos = [ordered]@{}
foreach ($nome in $arquivos.Keys) { $tamanhos[$nome] = (Get-Item (Join-Path $origem $arquivos[$nome])).Length }
$lista = Join-Path ([IO.Path]::GetTempPath()) 'dados-gps.json'
[ordered]@{ data = (Get-Date -Format 'yyyy-MM-dd'); arquivos = $tamanhos } | ConvertTo-Json | Set-Content $lista -Encoding utf8NoBOM
Invoke-Adb push $lista "$destino/dados.json"
Remove-Item $lista
"Pronto: $($tamanhos.Count) arquivos, $([math]::Round(($tamanhos.Values | Measure-Object -Sum).Sum / 1MB)) MB."
