#!/usr/bin/env python3
"""校验 Theme.NES_PALETTE 与 ROM 实际调色板表逐字节一致。

判据（docs/06-rom-findings.md §15.1，运行时已双向闭环）：
  ROM 文件偏移 0x01C4（= PRG 内偏移 0x01B4）起 32 字节 = 8 组 x 4 色索引；
  6502 侧由 $E168 的 LDA $E1B4,Y / STA $2007 / CPY #$20 循环写入 $3F00-$3F1F。

本脚本**真正解析 src/ui/Theme.java**（不是内部复制一份常量），
否则改了 Java 也照样 PASS，就成了假判据。

ROM md5 1c2621cbed52235816642fec6bffbca1，24592 字节；仓库镜像
assets/galaxian_nes.nes 已验证同 md5。
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROM = os.path.join(ROOT, "assets", "galaxian_nes.nes")
JAVA = os.path.join(ROOT, "src", "ui", "Theme.java")
FILE_OFF, PRG_OFF = 0x01C4, 0x01B4

d = open(ROM, "rb").read()
if len(d) != 24592:
    print("RESULT: FAIL  ROM 大小异常 %d != 24592" % len(d))
    sys.exit(1)
rom = list(d[FILE_OFF:FILE_OFF + 32])
if len(rom) != 32:
    print("RESULT: FAIL  ROM 读取不足 32 字节")
    sys.exit(1)

src = open(JAVA, "r", encoding="utf-8").read()
blk = re.search(r"NES_PALETTE\s*=\s*\{(.*?)\n\s*\};", src, re.S)
if not blk:
    print("RESULT: FAIL  在 %s 中找不到 NES_PALETTE 定义" % JAVA)
    sys.exit(1)
java_rows = []
for line in blk.group(1).splitlines():
    vals = re.findall(r"0x([0-9A-Fa-f]{2})", line.split("//")[0])
    if len(vals) == 4:
        java_rows.append([int(v, 16) for v in vals])
java = [v for row in java_rows for v in row]
if len(java) != 32:
    print("RESULT: FAIL  从 Theme.java 解析到 %d 行，期望 8 行" % len(java_rows))
    sys.exit(1)

print("ROM   0x%04X (PRG+0x%04X): %s" % (FILE_OFF, PRG_OFF, " ".join("%02X" % v for v in rom)))
print("Theme NES_PALETTE      : %s" % (" ".join("%02X" % v for v in java),))
bad = [(i, java[i]) for i in range(32) if java[i] != rom[i]]
for i, j in bad:
    print("  DIFF idx%d ROM=%02X Java=%02X" % (i, rom[i], j))
if bad:
    print("RESULT: FAIL（%d 处不一致）" % len(bad))
    sys.exit(1)
# 注意：ROM 表本身后三行与 1/2/3 行重复（BG 组 5-7 与 1-3 同值），
# 所以**不能**要求 8 行互异，那是我自己臆造的判据。
if any(v[0] not in (0x0F, 0x00) for v in java_rows):
    print("RESULT: FAIL（组首字节不在 {0F,00}，与镜像语义冲突）")
    sys.exit(1)
print("RESULT: PASS  8x4 共 32 个调色板索引逐字节一致（源文件实时解析）")
