#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""CHR 双半页一致性校验（随 ./run.sh --test 第五组执行）。

为什么需要这个脚本
------------------
本 ROM 是 NROM（头 01 01 00 00）：1×16KB PRG + 1×8KB CHR，CHR 落在 PPU
$0000-$1FFF，文件偏移 0x4010。这 8KB 被拆成两张 **内容不同** 的 4KB 图案页：

    BG = 0x5010 .. 0x600F   → PPU $1000，$2000=0x90 的 bit4=1 选定，背景层用
    SP = 0x4010 .. 0x500F   → PPU $0000，bit3=0 选定，精灵层用

    【更正 2026-12】旧版此处把两页写反（BG=$0000/SP=$1000）。裁定依据：
    上游 InfoNES K6502_rw.h 的 $2000 写入处理按 R0_BG_ADDR=0x10(bit4)、
    R0_SP_ADDR=0x08(bit3) 重算基址（InfoNES.h:110-111），运行时 dump
    PPU_R0=0x90 → bit4=1、bit3=0 → BG=$1000、SP=$0000。
    注意：下方 D 组判据的「BG 页/SP 页」标签沿用旧口径（BG=文件前半页），
    数值本身不受影响；造型 tile 0x45-0x60 的墨量统计在文件后半页
    （0x5010 起，即真正的 BG 页 $1000）——「造型在精灵页」的旧推论
    因此存疑，待 fceux 权威对拍后另行裁定，本脚本只钉数值不改结论。

docs/06 §15.3 曾把两页的数字混在同一段里（「满 64 实心 13 枚」「全空 9 个」是
SP 页，而它上文渲染的 tile 0x41/0x43/0x38 是 BG 页），也漏查了 SP 页——而
造型 tile 恰恰只在 SP 页出现。本脚本把两页的统计分开算清楚，并钉住以下
不可回退的事实，防止再把背景页的实心填充当成「CHR 无造型」的证据：

  A. CHR 偏移 = 16 + PRG 块数×16384（不是 16+8192，那是 PRG 代码中段）；
  B. BG 与 SP 不是镜像：逐 tile 比对，188/256 枚不同；
  C. 字模页（tile = ASCII - 48）在 **两页都完整存在**，故 HUD 用哪页都对；
  D. 造型 tile 0x45-0x60 的墨量只在 SP 页成立（BG 页同址为 53/60，SP 页 72/126）；
  E. 全 CHR 512 枚里唯一图案 406、唯一非空 405（docs/05 的 405 口径）。

负测试说明：判据全部为等值断言，改 ROM 或改偏移都会失败，不是 test -s 弱判据。
"""
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROM = os.path.join(ROOT, "assets", "galaxian_nes.nes")

FAILS = []
PASSES = []


def ck(cond, label, detail=""):
    if cond:
        PASSES.append("%s  %s" % (label, detail))
    else:
        FAILS.append("%s  %s" % (label, detail))


def read_chr():
    d = open(ROM, "rb").read()
    if d[:4] != b"NES\x1a":
        sys.exit("不是 iNES 文件")
    prg_banks, chr_banks = d[4], d[5]
    off = 16 + prg_banks * 16384
    chr_ = d[off:off + chr_banks * 8192]
    return d, off, chr_


def cell(chr_, t):
    """返回 8×8 的 2bit 色槽数组（0=透明）。"""
    b = chr_[t * 16:t * 16 + 16]
    return [[((b[y] >> (7 - x)) & 1) | (((b[8 + y] >> (7 - x)) & 1) << 1)
             for x in range(8)] for y in range(8)]


def ink(chr_, t):
    return sum(1 for r in cell(chr_, t) for v in r if v)


def main():
    d, off, chr_ = read_chr()

    # A. 偏移
    ck(off == 0x4010, "A1 CHR 文件偏移", "off=0x%04X" % off)
    ck(len(chr_) == 8192, "A2 CHR 长度", "%d B" % len(chr_))
    # 错误偏移 0x2010 落在 PRG 代码里：512 枚全不重复且无实心，是最容易踩的坑
    wrong = d[16 + 8192:16 + 8192 + 8192]
    ck(len({wrong[t * 16:t * 16 + 16] for t in range(512)}) == 512,
       "A3 错误偏移(0x2010=PRG中段)确为 512 枚全异，可作反面对照",
       "唯一=%d/512" % len({wrong[t * 16:t * 16 + 16] for t in range(512)}))
    solid_wrong = sum(1 for t in range(512)
                      if sum(bin(x).count('1') for x in wrong[t * 16:t * 16 + 16]) == 128)
    solid_chr = sum(1 for t in range(512)
                    if sum(bin(x).count('1') for x in chr_[t * 16:t * 16 + 16]) == 128)
    ck(solid_wrong == 0 and solid_chr == 18,
       "A4 实心口径可区分两页：错误偏移 0 枚 / 真 CHR 18 枚",
       "错误偏移=%d，真 CHR=%d（另一口径「像素墨量64」为 22，勿混用）" % (solid_wrong, solid_chr))
    # §15.4 第 1 条：错误偏移的墨量指纹（原记「32-54」不实，实测 6-64 / 中位 42）
    wi = sorted(ink(wrong, t) for t in range(512))
    ck(wi[0] == 6 and wi[-1] == 64 and wi[256] == 42,
       "A5 错误偏移墨量区间 6-64 中位 42（§15.4 已按实测更正）",
       "min=%d max=%d 中位=%d" % (wi[0], wi[-1], wi[256]))

    bg, sp = chr_[:4096], chr_[4096:]

    # B. 两半页非镜像
    diff = sum(1 for t in range(256) if bg[t * 16:t * 16 + 16] != sp[t * 16:t * 16 + 16])
    ck(diff == 188, "B1 BG/SP 两半页非镜像", "%d/256 枚不同" % diff)

    # C. 字模页两页都在（tile = ASCII - 48）
    def glyph_sig(buf, t):
        return tuple(tuple(1 if v else 0 for v in r) for r in cell(buf, t))
    same_glyph = sum(1 for t in range(0, 10) if glyph_sig(bg, t) == glyph_sig(sp, t))
    same_abz = sum(1 for t in range(17, 43) if glyph_sig(bg, t) == glyph_sig(sp, t))
    ck(same_glyph == 10, "C1 数字 0-9 点阵两页一致", "%d/10" % same_glyph)
    ck(same_abz == 26, "C2 字母 A-Z 点阵两页一致", "%d/26" % same_abz)
    ck(ink(bg, 16) == 0, "C3 tile 16（'@'=空格）全空，与 -48 映射互证", "ink=%d" % ink(bg, 16))
    # 横杠 tile 43 是 HI-SCORE 的关键（Renderer.java:252）：实测只有第 4 行、5 个像素
    bar = cell(bg, 43)
    nonempty_rows = [y for y in range(8) if any(bar[y])]
    ck(nonempty_rows == [4] and sum(1 for v in bar[4] if v) == 5,
       "C4 tile 43 = 单行 5 像素的居中横杠（HI-SCORE 用）",
       "非空行=%s 该行墨点=%d" % (nonempty_rows, sum(1 for v in bar[4] if v)))
    ck(bg[43 * 16:43 * 16 + 16] == sp[43 * 16:43 * 16 + 16],
       "C5 tile 43 两页同数据（HUD 取哪页都对）", "")

    # D. 造型 tile 的墨量只在 SP 页成立（docs/06 §13.4 动画用到的 7 个基址）
    bases = (0x45, 0x49, 0x4D, 0x51, 0x55, 0x59, 0x5D)
    sp_tot = {b: sum(ink(sp, t) for t in range(b, b + 4)) for b in bases}
    bg_tot = {b: sum(ink(bg, t) for t in range(b, b + 4)) for b in bases}
    ck(sp_tot[0x45] == 72 and sp_tot[0x5D] == 126,
       "D1 SP 页首/末动画块合计墨点=72/126", "实测 %d/%d" % (sp_tot[0x45], sp_tot[0x5D]))
    # §15.6 表列出全部 7 块的墨点，一并钉住（docs/06 正文引用了这张表）
    EXPECT = {0x45: 72, 0x49: 181, 0x4D: 220, 0x51: 197, 0x55: 205, 0x59: 153, 0x5D: 126}
    bad = {hex(b): (sp_tot[b], EXPECT[b]) for b in EXPECT if sp_tot[b] != EXPECT[b]}
    ck(not bad, "D6 SP 页 7 个动画块墨点与 §15.6 表一致",
       '全等 %s' % sorted(EXPECT.values()) if not bad else str(bad))
    ck(bg_tot[0x45] == 53 and bg_tot[0x5D] == 60,
       "D2 BG 页同址墨点=53/60（两页差异显著，不可混用）",
       "实测 %d/%d" % (bg_tot[0x45], bg_tot[0x5D]))
    # §15.6 补充证据：4D-50 块有三枚**整幅纯色**（全 64 像素同落色槽 3），
    # 这是「该块不是带轮廓造型」的直接数据；无论 4 枚怎么排列、翻转与否都成立。
    def slot_cnt(buf, t):
        from collections import Counter
        return Counter(v for r in cell(buf, t) for v in r)
    solid3 = [t for t in (0x4D, 0x4E, 0x4F, 0x50) if slot_cnt(sp, t).get(3, 0) == 64]
    ck(solid3 == [0x4D, 0x4E, 0x4F],
       "D7 SP 页 4D/4E/4F 各为整枚纯色填充（色槽 3），50 才是散点",
       "满槽3 = %s；tile 50 色槽计数 %s → 3*64+28=220 与 D6 自洽"
       % ([hex(x) for x in solid3], dict(sorted(slot_cnt(sp, 0x50).items()))))
    # §15.3 引用的背景页实心填充（合法大面积填充，不是数据损坏）
    ck(ink(bg, 0x41) == 64 and ink(bg, 0x43) == 64 and ink(bg, 0x38) == 62,
       "D3 BG 页 0x41/0x43 满格、0x38 墨量62（§15.3 引用值）", "")
    # 分页统计：把 §15.3 混起来的两组数字拆开钉住
    def stat(buf, lo, hi):
        inks = [ink(buf, t) for t in range(lo, hi)]
        return (round(sum(inks) / len(inks), 1), inks.count(0), inks.count(64))
    bstat, sstat = stat(bg, 0x2B, 256), stat(sp, 0x2B, 256)
    ck(bstat == (27.6, 2, 9), "D4 BG 页 0x2B-0xFF：均值/全空/满格 = 27.6/2/9",
       "实测 %s" % (bstat,))
    ck(sstat == (26.6, 9, 13), "D5 SP 页 0x2B-0xFF：均值/全空/满格 = 26.6/9/13",
       "实测 %s（§15.3 的「全空9」「实心13」实为此页，当时未标注）" % (sstat,))

    # E. 全 CHR 唯一数（docs/05 的 405 口径）
    pats = [chr_[t * 16:t * 16 + 16] for t in range(512)]
    uniq = len(set(pats))
    uniq_nonempty = len({p for p in pats if any(p)})
    ck(uniq == 406, "E1 唯一图案（含空）406/512", "%d" % uniq)
    ck(uniq_nonempty == 405, "E2 唯一非空 405（README/docs05 口径）", "%d" % uniq_nonempty)
    ck(sum(1 for p in pats if not any(p)) == 13, "E3 全空 tile 13 枚", "")

    for s in PASSES:
        print("  PASS  " + s)
    for s in FAILS:
        print("  FAIL  " + s)
    print("%s %d / FAIL %d  [CHR 双半页]" % ("PASS" if not FAILS else "FAIL",
                                            len(PASSES), len(FAILS)))
    return 1 if FAILS else 0


if __name__ == "__main__":
    sys.exit(main())
