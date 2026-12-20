# One-click debug APK build with the persistent Windows toolchain.
# Usage: .\scripts\build-apk.ps1 [extra gradle args]
$ErrorActionPreference = "Stop"

. (Join-Path $PSScriptRoot "build-env.ps1")

$required = @(
    $env:JAVA_HOME,
    $env:GRADLE_HOME,
    $env:ANDROID_HOME,
    (Join-Path $env:BUILD_ENV_ROOT "mingw64"),
    (Join-Path $env:CARGO_HOME "bin")
)
foreach ($p in $required) {
    if (-not (Test-Path $p)) { throw "Missing toolchain: $p" }
}

$ProjectDir = Split-Path $PSScriptRoot -Parent
Push-Location $ProjectDir
try {
    & (Join-Path $env:GRADLE_HOME "bin\gradle.bat") :app:assembleDebug --console=plain @args
    if ($LASTEXITCODE -ne 0) { throw "Gradle build failed" }
} finally {
    Pop-Location
}

$apk = Join-Path $ProjectDir "app\build\outputs\apk\debug\app-debug.apk"
Write-Output ""
Write-Output "APK: $apk"
$hash = Get-FileHash $apk -Algorithm SHA256
Write-Output "SHA256: $($hash.Hash)"
Write-Output "Size: $((Get-Item $apk).Length) bytes"
