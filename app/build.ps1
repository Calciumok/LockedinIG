# Compila build\Lockedinig.apk sin Gradle (Windows PowerShell 5.1)
# Uso: powershell -ExecutionPolicy Bypass -File build.ps1 -Keystore ruta.jks [-AndroidHome ruta] [-JavaHome ruta]
param(
    [string]$AndroidHome = $env:ANDROID_HOME,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Keystore  # tu llave de firma (.jks)
)
$ErrorActionPreference = 'Stop'

function Assert-File($ruta) {
    if (-not (Test-Path -LiteralPath $ruta)) { throw "No se encuentra: $ruta" }
    return $ruta
}

function Invoke-Tool($exe, [string[]]$argumentos) {
    & $exe @argumentos
    if ($LASTEXITCODE -ne 0) { throw "Fallo $exe (codigo $LASTEXITCODE)" }
}

# Carpeta con la version mas alta; ignora previews y extensiones
function Get-Newest($padre, $patron) {
    Assert-File $padre | Out-Null
    $mejor = Get-ChildItem -LiteralPath $padre -Directory |
        Where-Object { $_.Name -match $patron } |
        Sort-Object { $null = $_.Name -match $patron; $v = $Matches[1]; if ($v -notmatch '\.') { $v = "$v.0" }; [version]$v } |
        Select-Object -Last 1
    if (-not $mejor) { throw "No hay ninguna version instalada en $padre" }
    return $mejor.FullName
}

if (-not $AndroidHome) { throw 'Define ANDROID_HOME o usa -AndroidHome (carpeta del SDK de Android)' }
if (-not $JavaHome) { throw 'Define JAVA_HOME o usa -JavaHome (carpeta del JDK 11 o superior)' }

$herramientas = Get-Newest (Join-Path $AndroidHome 'build-tools') '^(\d+(\.\d+)*)$'
$plataforma = Get-Newest (Join-Path $AndroidHome 'platforms') '^android-(\d+(\.\d+)?)$'

$androidJar = Assert-File (Join-Path $plataforma 'android.jar')
$aapt2 = Assert-File (Join-Path $herramientas 'aapt2.exe')
$d8 = Assert-File (Join-Path $herramientas 'd8.bat')
$zipalign = Assert-File (Join-Path $herramientas 'zipalign.exe')
$apksigner = Assert-File (Join-Path $herramientas 'apksigner.bat')
$javac = Assert-File (Join-Path $JavaHome 'bin\javac.exe')
$jar = Assert-File (Join-Path $JavaHome 'bin\jar.exe')
if (-not $Keystore) { throw 'Usa -Keystore con tu llave de firma (.jks); ver README' }
Assert-File $Keystore | Out-Null
$userscript = Assert-File (Join-Path $PSScriptRoot '..\solo-mensajes.user.js')

# d8.bat y apksigner.bat buscan java aqui
$env:JAVA_HOME = $JavaHome
$env:Path = (Join-Path $JavaHome 'bin') + ';' + $env:Path

$build = Join-Path $PSScriptRoot 'build'
if (Test-Path -LiteralPath $build) { Remove-Item -LiteralPath $build -Recurse -Force }
$assets = Join-Path $build 'assets'
$clases = Join-Path $build 'classes'
$dex = Join-Path $build 'dex'
New-Item -ItemType Directory -Force $assets, $clases, $dex | Out-Null
Copy-Item -LiteralPath $userscript -Destination $assets

$sinAlinear = Join-Path $build 'sin-alinear.apk'
$alineado = Join-Path $build 'alineado.apk'
$apk = Join-Path $build 'Lockedinig.apk'

$resZip = Join-Path $build 'res.zip'
Invoke-Tool $aapt2 @('compile', '--dir', (Join-Path $PSScriptRoot 'res'), '-o', $resZip)
$gen = Join-Path $build 'gen'  # R.java
Invoke-Tool $aapt2 @('link', '-o', $sinAlinear, '-I', $androidJar, '--java', $gen,
    '--manifest', (Join-Path $PSScriptRoot 'AndroidManifest.xml'), '-A', $assets, $resZip)

$fuentes = @(Get-ChildItem (Join-Path $PSScriptRoot 'src'), $gen -Recurse -Filter *.java | ForEach-Object { $_.FullName })
Invoke-Tool $javac (@('-encoding', 'UTF-8', '--release', '11', '-classpath', $androidJar, '-d', $clases) + $fuentes)

$compiladas = @(Get-ChildItem $clases -Recurse -Filter *.class | ForEach-Object { $_.FullName })
Invoke-Tool $d8 (@('--lib', $androidJar, '--min-api', '26', '--output', $dex) + $compiladas)

Invoke-Tool $jar @('uf', $sinAlinear, '-C', $dex, 'classes.dex')
Invoke-Tool $zipalign @('-f', '-p', '4', $sinAlinear, $alineado)

# apksigner pide la contrasena: no se escribe en ningun archivo
Invoke-Tool $apksigner @('sign', '--ks', $Keystore, '--out', $apk, $alineado)
Invoke-Tool $apksigner @('verify', $apk)

Write-Host "Listo: $apk"
