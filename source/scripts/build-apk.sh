#!/usr/bin/env bash
# 统一构建入口：固定使用持久化环境，先自检再构建 debug APK。
# 用法：scripts/build-apk.sh [额外的 gradle 参数]
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# shellcheck source=scripts/build-env.sh
source "$ROOT_DIR/scripts/build-env.sh"

"$ROOT_DIR/scripts/setup-build-env.sh"

cd "$ROOT_DIR"
# shellcheck disable=SC2086
"$GRADLE_HOME/bin/gradle" :app:assembleDebug --console=plain ${BUILD_JVM_PROXY_ARGS:-} "$@"

APK="$ROOT_DIR/app/build/outputs/apk/debug/app-debug.apk"
echo
echo "APK: $APK"
sha256sum "$APK"
