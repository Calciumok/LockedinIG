# Crea tu llave si no existe, compila y deja el APK en la raiz. Las contrasenas las pides tu.
$ErrorActionPreference = 'Stop'
$jdk = (Get-ChildItem "$env:USERPROFILE\android-tools\jdk" -Directory | Select-Object -First 1).FullName
$llave = "$env:USERPROFILE\solo-mensajes.jks"
if (-not (Test-Path -LiteralPath $llave)) {
    Write-Host 'Elige una contrasena (minimo 6 caracteres). No se ve al escribirla.'
    & "$jdk\bin\keytool.exe" -genkeypair -keystore $llave -alias solo -keyalg RSA -keysize 2048 -validity 10000 -dname CN=SoloMensajes
    if ($LASTEXITCODE -ne 0) { throw 'No se creo la llave' }
}
Write-Host 'Compilando. Al final pide otra vez tu contrasena.'
& "$PSScriptRoot\build.ps1" -AndroidHome "$env:USERPROFILE\android-tools\sdk" -JavaHome $jdk -Keystore $llave
Copy-Item -LiteralPath "$PSScriptRoot\build\Lockedinig.apk" -Destination "$PSScriptRoot\..\Lockedinig.apk" -Force
Write-Host 'APK listo para publicar: Lockedinig.apk'
