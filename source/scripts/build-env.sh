#!/usr/bin/env bash
# 持久化构建环境（source 使用）。
# JDK / Gradle / Cargo / Rustup / Gradle 缓存全部放在 /workspace/.buildenv，
# Android SDK 放在 /workspace/.android-sdk。这些目录都在持久化的工作区里，
# 不会因为会话重置而丢失，避免每次重新下载 Toolchain、Rust Android target 和依赖。
#
# 用法：
#   source scripts/build-env.sh
#   "$GRADLE_HOME/bin/gradle" :app:assembleDebug

export BUILD_ENV_ROOT="${BUILD_ENV_ROOT:-/workspace/.buildenv}"

export JAVA_HOME="$BUILD_ENV_ROOT/jdk"
export GRADLE_HOME="$BUILD_ENV_ROOT/gradle-dist"
export CARGO_HOME="$BUILD_ENV_ROOT/cargo"
export RUSTUP_HOME="$BUILD_ENV_ROOT/rustup"
export GRADLE_USER_HOME="$BUILD_ENV_ROOT/gradle"

export ANDROID_HOME="${ANDROID_HOME:-/workspace/.android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

export PATH="$JAVA_HOME/bin:$CARGO_HOME/bin:$GRADLE_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"

export NDK_VERSION="27.2.12479018"
export RUST_ANDROID_TARGETS="aarch64-linux-android x86_64-linux-android"

# 有代理时一并传给 Gradle / Cargo 下载依赖
if [[ -n "${HTTPS_PROXY:-}" ]]; then
  _proxy="${HTTPS_PROXY#*://}"
  _host="${_proxy%%:*}"
  _port="${_proxy##*:}"
  if [[ "$_port" != "$_proxy" ]]; then
    export BUILD_JVM_PROXY_ARGS="-Dhttp.proxyHost=$_host -Dhttp.proxyPort=$_port -Dhttps.proxyHost=$_host -Dhttps.proxyPort=$_port"
  fi
  unset _proxy _host _port
fi
