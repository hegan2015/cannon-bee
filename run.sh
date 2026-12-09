#!/usr/bin/env bash
# 大炮打蜜蜂（Galaxian 复刻）启动脚本
#   ./run.sh            编译并启动游戏
#   ./run.sh --test     只跑无头自测（model + ui），不启动窗口
#   ./run.sh --sound    打开音效试听台（调音效用）
#   ./run.sh --probe    导出诊断截图到 out/probe/
#   ./run.sh --clean    清理 out/
set -euo pipefail
cd "$(dirname "$0")"

SRC_DIRS="src/model src/audio src/ui"
OUT=out

build() {
  mkdir -p "$OUT"
  # shellcheck disable=SC2086
  javac --release 17 -encoding UTF-8 -d "$OUT" $(find $SRC_DIRS -name '*.java')
}

case "${1:-}" in
  --clean)
    rm -rf "$OUT"
    echo "已清理 $OUT"
    ;;
  --test)
    build
    echo "=== 规则内核自测 ==="
    java -cp "$OUT" model.SelfTest
    echo
    echo "=== 渲染自测（无头） ==="
    java -Djava.awt.headless=true -cp "$OUT" ui.UiSelfTest
    echo
    echo "=== 音频采样库自测（无头） ==="
    java -cp "$OUT" audio.AudioSelfTest
    echo
    echo "=== ROM 常量一致性自测 ==="
    python3 tools/verify_theme_palette.py
    echo
    echo "=== CHR 双半页一致性自测 ==="
    python3 tools/verify_chr_pages.py
    ;;
  --sound)
    build
    exec java -cp "$OUT" audio.SoundLab
    ;;
  --probe)
    build
    java -Djava.awt.headless=true -cp "$OUT" ui.UiProbe "$OUT/probe"
    ;;
  "")
    build
    exec java -cp "$OUT" ui.GalaxianGame
    ;;
  *)
    echo "未知参数：$1（可用：--test / --sound / --probe / --clean）" >&2
    exit 2
    ;;
esac
