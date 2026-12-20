#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
RUST_DIR="$ROOT_DIR/rust"
OUT_DIR="$RUST_DIR/jniLibs"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -n "${ANDROID_SDK_ROOT:-}" ]]; then
    ANDROID_NDK_HOME="$ANDROID_SDK_ROOT/ndk/27.2.12479018"
  elif [[ -f "$ROOT_DIR/local.properties" ]]; then
    SDK_DIR="$(sed -n 's/^sdk.dir=//p' "$ROOT_DIR/local.properties" | head -n 1)"
    ANDROID_NDK_HOME="$SDK_DIR/ndk/27.2.12479018"
  fi
fi

if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "Android NDK not found. Set ANDROID_NDK_HOME or sdk.dir in local.properties." >&2
  exit 1
fi

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [[ ! -d "$TOOLCHAIN" ]]; then
  TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/darwin-x86_64/bin"
fi

export CC_aarch64_linux_android="$TOOLCHAIN/aarch64-linux-android30-clang"
export AR_aarch64_linux_android="$TOOLCHAIN/llvm-ar"
export RANLIB_aarch64_linux_android="$TOOLCHAIN/llvm-ranlib"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android30-clang"

export CC_x86_64_linux_android="$TOOLCHAIN/x86_64-linux-android30-clang"
export AR_x86_64_linux_android="$TOOLCHAIN/llvm-ar"
export RANLIB_x86_64_linux_android="$TOOLCHAIN/llvm-ranlib"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$TOOLCHAIN/x86_64-linux-android30-clang"

export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"

mkdir -p "$OUT_DIR/arm64-v8a" "$OUT_DIR/x86_64"

cd "$RUST_DIR"
cargo build --release -p nyapic-ffi --target aarch64-linux-android
cargo build --release -p nyapic-ffi --target x86_64-linux-android

cp "$RUST_DIR/target/aarch64-linux-android/release/libnyapic_ffi.so" "$OUT_DIR/arm64-v8a/"
cp "$RUST_DIR/target/x86_64-linux-android/release/libnyapic_ffi.so" "$OUT_DIR/x86_64/"

echo "Rust libraries written to $OUT_DIR"
