#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""从 小蜜蜂.nes 的 CHR 区提取 ROM 自己的「文本布局表」，输出到 stdout。

表格式（实测，非推断）：每条记录 = 2A <row> <col> <原始ASCII 文本>，
记录之间以 2A 分隔，整表以 2A FF FF 哨兵结束。

(row, col) 语义由表内两条独立证据交叉证实（见 docs/06 §14）：
  · "1UP"(col 2) / "HI-SCORE"(col 9) / "2UP"(col 20) 同为 row 3，左右中三点一线；
  · "(c)1979 1984 NAMCO LTD"(row 24) 与 "ALL RIGHTS RESERVED"(row 26) 是两行版权页脚。

字符解码沿用 ROM 惯例：tile = ASCII - 48，其中 '@'→16 空白、'['→43 连字符、
']'→45 版权符 ©；且 ':' ';' '<' '=' 落在 **标签字号数字组**（tile 10-15 =
1,2,3,7,8,9），所以 ":UP" 即 "1UP"、";UP" 即 "2UP"。

用法：python3 tools/extract_text_table.py [rom]
"""
import sys
import os

ROM = sys.argv[1] if len(sys.argv) > 1 else os.path.join(
    os.path.dirname(os.path.abspath(__file__)), '..', 'assets', 'galaxian_nes.nes')

LBL_DIGITS = {0x3A: '1', 0x3B: '2', 0x3C: '3', 0x3D: '7', 0x3E: '8', 0x3F: '9'}
SPECIAL = {0x40: ' ', 0x5B: '-', 0x5D: '(c)'}

data = open(ROM, 'rb').read()
if data[:4] != b'NES\x1a':
    raise SystemExit('不是 iNES 文件')
n_prg, n_chr = data[4], data[5]
chr_ = data[16 + n_prg * 16384: 16 + n_prg * 16384 + n_chr * 8192]


def decode(raw):
    """原始 ASCII 记录体 -> 屏幕字符。非可打印字节保留为 <XX>。"""
    out = []
    for b in raw:
        if b in SPECIAL:
            out.append(SPECIAL[b])
        elif b in LBL_DIGITS:
            out.append(LBL_DIGITS[b])
        elif 0x30 <= b <= 0x7E:
            out.append(chr(b))
        else:
            out.append('<%02X>' % b)
    return ''.join(out)


def scan(lo, hi):
    """按 2A 切分，记录体 = 下一个 2A 之前的全部字节（2A 本身不属正文）。"""
    starts = [i for i in range(lo, hi) if chr_[i] == 0x2A]
    recs = []
    for k, s in enumerate(starts):
        row, col = chr_[s + 1], chr_[s + 2]
        if row == 0xFF or not (1 <= row <= 29) or not (0 <= col <= 31):
            continue
        end = starts[k + 1] if k + 1 < len(starts) else hi
        body = chr_[s + 3:end]
        if not (2 <= len(body) <= 40):
            continue
        # 图标字节 0xD0-0xD2 在表内以 > 分隔，这里原样保留
        recs.append((s, row, col, body))
    return recs


recs = scan(0x1583, 0x1800)
print('# 文本布局表（自动生成，勿手改）')
print('# ROM: %s' % os.path.relpath(ROM, os.path.join(os.path.dirname(
    os.path.abspath(__file__)), '..')))
print('# 记录格式: 2A <row> <col> <原始ASCII>；哨兵 2A FF FF')
print('# 命令: python3 tools/extract_text_table.py > docs/evidence/text_table.txt')
print('# CHR 内偏移区间: 0x1583-0x17FD（%d 条）；同一表被搬到 RAM $0400+ 后使用'
      % len(recs))
print()
print('# CHR 为 PPU $0000-$1FFF 的 8KB ROM，故 PPU 地址 = CHR 偏移本身')
print('%-9s %-9s %-9s %-4s %-4s %s' % ('CHRoff', 'PPU', 'VRAM', 'row', 'col', '解码文本'))
for off, row, col, body in recs:
    print('$%04X    $%04X    $%04X    %-4d %-4d %s' % (
        off, off, 0x2000 + row * 32 + col, row, col, decode(body)))
