# Persistent Windows build environment (dot-source to use in current session).
# Usage:
#   . .\scripts\build-env.ps1
#   .\scripts\build-apk.ps1
$WorkspaceRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
if (-not $env:BUILD_ENV_ROOT) { $env:BUILD_ENV_ROOT = Join-Path $WorkspaceRoot ".buildenv" }

$env:JAVA_HOME = Join-Path $env:BUILD_ENV_ROOT "jdk"
$env:GRADLE_HOME = Join-Path $env:BUILD_ENV_ROOT "gradle-dist"
$env:CARGO_HOME = Join-Path $env:BUILD_ENV_ROOT "cargo"
$env:RUSTUP_HOME = Join-Path $env:BUILD_ENV_ROOT "rustup"
$env:GRADLE_USER_HOME = Join-Path $env:BUILD_ENV_ROOT "gradle"

$env:ANDROID_HOME = Join-Path $WorkspaceRoot ".android-sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

$env:NDK_VERSION = "27.2.12479018"
$env:RUST_ANDROID_TARGETS = "aarch64-linux-android x86_64-linux-android"

$env:PATH = "$($env:JAVA_HOME)\bin;$($env:CARGO_HOME)\bin;$($env:GRADLE_HOME)\bin;" +
    "$($env:ANDROID_HOME)\cmdline-tools\latest\bin;$($env:ANDROID_HOME)\platform-tools;" +
    "$($env:BUILD_ENV_ROOT)\mingw64\bin;$env:PATH"
