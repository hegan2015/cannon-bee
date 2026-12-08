#!/usr/bin/env python3
"""从 assets/galaxian_nes.nes 提取 CHR，生成自包含的 src/ui/NesTiles.java。

产物是一个 base64 常量 + 8x8 取点函数，避免运行时依赖外部图片/ROM 文件。
只提取图形数据，不做语义判定（造型→兵种的映射由 ui.NesSprites 负责）。

用法：python3 tools/gen_nes_tiles.py
"""
import base64
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROM = os.path.join(ROOT, "assets", "galaxian_nes.nes")
OUT = os.path.join(ROOT, "src", "ui", "NesTiles.java")

d = open(ROM, "rb").read()
if d[:4] != b"NES\x1a":
    sys.exit("不是 iNES 文件")
prg_banks, chr_banks = d[4], d[5]
chr_ = d[16 + prg_banks * 16384: 16 + prg_banks * 16384 + chr_banks * 8192]
if len(chr_) != 8192:
    sys.exit(f"CHR 长度异常: {len(chr_)}")

b64 = base64.b64encode(chr_).decode()
lines, width = [], 100
for i in range(0, len(b64), width):
    lines.append('        "' + b64[i:i + width] + '"')
blob = " +\n".join(lines)

src = """package ui;

import java.util.Base64;

/**
 * NES《Galaxian》(1984) CHR 字模数据，逐字节来自 {@code assets/galaxian_nes.nes}。
 *
 * <p>由 {@code tools/gen_nes_tiles.py} 自动生成，请勿手改：要换素材就换 ROM 再重跑脚本。
 * 512 个 8×8 tile、每 tile 16 字节（前 8 字节 = plane0，后 8 字节 = plane1），
 * 每个像素 2 bit 色槽索引（0 = 透明）。
 *
 * <p>这里只存**图形数据**，不含任何「哪个 tile 是蜜蜂」的语义判断——
 * 那属于 {@link NesSprites}，改动时两者分开，便于对照 ROM 复核。
 */
public final class NesTiles {

    /** tile 总数（8192 字节 / 16）。 */
    public static final int TILE_COUNT = 512;

    private static final byte[] CHR = Base64.getDecoder().decode(
""" + blob + """);

    private NesTiles() { }

    /** 取某个 tile 内 (x,y) 的色槽索引，0-3；0 表示透明。 */
    public static int indexAt(int tile, int x, int y) {
        int base = tile * 16;
        int lo = CHR[base + y] & 0xFF;
        int hi = CHR[base + 8 + y] & 0xFF;
        int bit = 7 - x;
        return ((lo >> bit) & 1) | (((hi >> bit) & 1) << 1);
    }

    /** 该 tile 是否有任何非透明像素。 */
    public static boolean isBlank(int tile) {
        int base = tile * 16;
        for (int i = 0; i < 16; i++) {
            if (CHR[base + i] != 0) return false;
        }
        return true;
    }

    /** 供自检：某 tile 的非透明像素数。 */
    public static int fillCount(int tile) {
        int n = 0;
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                if (indexAt(tile, x, y) != 0) n++;
            }
        }
        return n;
    }
}
"""
open(OUT, "w").write(src)
print(f"写出 {OUT}  ({os.path.getsize(OUT)} 字节)  CHR=8192B tile={len(chr_)//16}")
