#!/bin/sh
# 构建外部独立 oracle：上游 InfoNES 核心 + headless 系统层。
#
# 为什么需要它：docs/06 §10/§11/§14.12/§15.6 已把「静态考古」与「自研核零安装」
# 两条路线关闭为负结论。造型 tile→兵种配对、关卡/编队、计分数值三项必须靠
# 真实模拟器的运行时 dump。本机无 brew / 无 SDL2，故改编译上游纯 C++ 核心。
#
# 独立性边界（重要）：
#   * CPU / PPU / APU / mapper 全部是上游 InfoNES 代码，未作任何修改；
#   * 本地只写 InfoNES_System.h 要求的系统钩子（读 ROM、注入手柄、导出内存）；
#   * 采信前必须跑 --selftest，与已入库的 tools/verify_chr_pages.py 已知答案对拍。
#
# 上游来源：https://github.com/jay-kumogata/InfoNES （Apache-2.0，见 LICENSE.InfoNES）
# 用法：sh tools/oracle/build.sh          # 下载到 .tmp/ 并编译出 .tmp/oracle/nesdump
set -e

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
WORK="$ROOT/.tmp/oracle"
BIN="$WORK/nesdump"
SRC="$WORK/InfoNES-master/src"

mkdir -p "$WORK"

if [ ! -d "$SRC" ]; then
  echo "downloading upstream InfoNES ..."
  curl -sSL -m 180 -o "$WORK/infones.tar.gz" \
    https://codeload.github.com/jay-kumogata/InfoNES/tar.gz/refs/heads/master
  tar xzf "$WORK/infones.tar.gz" -C "$WORK"
fi

# 注意：mapper/*.cpp 由 InfoNES_Mapper.cpp 整体 #include，不可单独编译。
clang++ -O1 -w -std=c++03 -I "$SRC" -o "$BIN" \
  "$ROOT/tools/oracle/headless.cpp" \
  "$SRC/K6502.cpp" \
  "$SRC/InfoNES.cpp" \
  "$SRC/InfoNES_Mapper.cpp" \
  "$SRC/InfoNES_pAPU.cpp" \
  -lm

echo "built $BIN"
"$BIN" "$ROOT/assets/galaxian_nes.nes" --selftest