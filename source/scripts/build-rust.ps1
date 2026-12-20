# Build Rust FFI libraries for Android (arm64-v8a + x86_64) and copy them to rust/jniLibs.
# Works when launched directly or from Gradle's buildRust task (no prior env setup needed).
$ErrorActionPreference = "Stop"

$ProjectDir = Split-Path $PSScriptRoot -Parent          # ...\NyaPic
$WorkspaceRoot = Split-Path $ProjectDir -Parent          # ...\NyaPic (workspace)
$RustDir = Join-Path $ProjectDir "rust"
$OutDir = Join-Path $RustDir "jniLibs"

# Self-contained toolchain lookup (Gradle Exec inherits env, direct runs may not).
$envRoot = if ($env:BUILD_ENV_ROOT) { $env:BUILD_ENV_ROOT } else { Join-Path $WorkspaceRoot ".buildenv" }
if (-not $env:CARGO_HOME -and (Test-Path (Join-Path $envRoot "cargo"))) { $env:CARGO_HOME = Join-Path $envRoot "cargo" }
if (-not $env:RUSTUP_HOME -and (Test-Path (Join-Path $envRoot "rustup"))) { $env:RUSTUP_HOME = Join-Path $envRoot "rustup" }
if (Test-Path (Join-Path $env:CARGO_HOME "bin")) {
    $env:PATH = "$(Join-Path $env:CARGO_HOME 'bin');$(Join-Path $envRoot 'mingw64\bin');$env:PATH"
}

$ndk = $env:ANDROID_NDK_HOME
if (-not $ndk -or -not (Test-Path $ndk)) {
    $sdk = $env:ANDROID_SDK_ROOT
    if (-not $sdk -and (Test-Path (Join-Path $ProjectDir "local.properties"))) {
        $line = Get-Content (Join-Path $ProjectDir "local.properties") |
            Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
        if ($line) { $sdk = ($line -replace '^sdk\.dir=', '').Trim() }
    }
    $ndkVersion = if ($env:NDK_VERSION) { $env:NDK_VERSION } else { "27.2.12479018" }
    if ($sdk) { $ndk = Join-Path $sdk ("ndk\" + $ndkVersion) }
}
if (-not $ndk -or -not (Test-Path $ndk)) {
    throw "Android NDK not found. Set ANDROID_NDK_HOME or sdk.dir in local.properties."
}

$toolchain = Join-Path $ndk "toolchains\llvm\prebuilt\windows-x86_64\bin"
if (-not (Test-Path $toolchain)) { throw "NDK toolchain not found: $toolchain" }

$env:CC_aarch64_linux_android = Join-Path $toolchain "aarch64-linux-android30-clang.cmd"
$env:AR_aarch64_linux_android = Join-Path $toolchain "llvm-ar.exe"
$env:RANLIB_aarch64_linux_android = Join-Path $toolchain "llvm-ranlib.exe"
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $env:CC_aarch64_linux_android
$env:CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS = "-C link-arg=-Wl,-z,max-page-size=16384"

$env:CC_x86_64_linux_android = Join-Path $toolchain "x86_64-linux-android30-clang.cmd"
$env:AR_x86_64_linux_android = Join-Path $toolchain "llvm-ar.exe"
$env:RANLIB_x86_64_linux_android = Join-Path $toolchain "llvm-ranlib.exe"
$env:CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER = $env:CC_x86_64_linux_android
$env:CARGO_TARGET_X86_64_LINUX_ANDROID_RUSTFLAGS = "-C link-arg=-Wl,-z,max-page-size=16384"

New-Item -ItemType Directory -Force (Join-Path $OutDir "arm64-v8a"), (Join-Path $OutDir "x86_64") | Out-Null

Push-Location $RustDir
try {
    & cargo build --release -p nyapic-ffi --target aarch64-linux-android
    if ($LASTEXITCODE -ne 0) { throw "cargo build failed: aarch64-linux-android" }
    & cargo build --release -p nyapic-ffi --target x86_64-linux-android
    if ($LASTEXITCODE -ne 0) { throw "cargo build failed: x86_64-linux-android" }
} finally {
    Pop-Location
}

Copy-Item (Join-Path $RustDir "target\aarch64-linux-android\release\libnyapic_ffi.so") (Join-Path $OutDir "arm64-v8a\") -Force
Copy-Item (Join-Path $RustDir "target\x86_64-linux-android\release\libnyapic_ffi.so") (Join-Path $OutDir "x86_64\") -Force

Write-Output "Rust libraries written to $OutDir"
