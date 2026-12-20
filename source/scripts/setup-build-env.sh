#!/usr/bin/env bash
# 环境自检 / 自动补装。可重复执行（幂等）。
# 检查 JDK、Gradle、Android SDK/NDK、Rust 及 Android 编译目标，缺什么装什么。
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/build-env.sh
source "$ROOT_DIR/scripts/build-env.sh"

missing=0
report() { printf '  [%s] %s\n' "$1" "$2"; }

echo "== 构建环境检查（$BUILD_ENV_ROOT）=="

if [[ -x "$JAVA_HOME/bin/java" ]]; then
  report OK "JDK $("$JAVA_HOME/bin/java" -version 2>&1 | head -1 | sed 's/.*"\(.*\)".*/\1/')"
else
  report FAIL "缺少 JDK：$JAVA_HOME"; missing=1
fi

if [[ -x "$GRADLE_HOME/bin/gradle" ]]; then
  report OK "Gradle $("$GRADLE_HOME/bin/gradle" --version 2>/dev/null | sed -n 's/^Gradle //p' | head -1)"
else
  report FAIL "缺少 Gradle：$GRADLE_HOME"; missing=1
fi

if [[ -d "$ANDROID_HOME/platforms" ]]; then
  report OK "Android SDK：$ANDROID_HOME"
else
  report FAIL "缺少 Android SDK：$ANDROID_HOME"; missing=1
fi

if [[ ! -d "$ANDROID_HOME/ndk/$NDK_VERSION" ]]; then
  echo "  [安装] NDK $NDK_VERSION"
  yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install "ndk;$NDK_VERSION" >/dev/null
fi
[[ -d "$ANDROID_HOME/ndk/$NDK_VERSION" ]] && report OK "NDK $NDK_VERSION"

if ! command -v rustup >/dev/null 2>&1; then
  report FAIL "缺少 rustup（CARGO_HOME=$CARGO_HOME）"; missing=1
else
  installed="$(rustup target list --installed)"
  to_add=""
  for target in $RUST_ANDROID_TARGETS; do
    grep -qx "$target" <<<"$installed" || to_add="$to_add $target"
  done
  if [[ -n "$to_add" ]]; then
    echo "  [安装] Rust target:$to_add"
    rustup target add $to_add
  fi
  report OK "Rust $(rustc --version | awk '{print $2}') + Android targets"
fi

if [[ $missing -ne 0 ]]; then
  echo "环境不完整：以上 FAIL 项需要手动恢复（不要删除 $BUILD_ENV_ROOT 与 $ANDROID_HOME）。" >&2
  exit 1
fi
echo "== 环境就绪 =="
