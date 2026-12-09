#!/usr/bin/env python3
"""把 NES 小蜜蜂.nes 的 CHR 渲染成带 tile 编号的放大图，用于人工判定造型归属。

用法：python3 tools/render_chr.py <lo> <hi> <out.png> [scale] [--sp]
      --sp 表示按「精灵页」取图（CHR 第二个 4KB，即 PPU $1000-$1FFF），
      此时 lo/hi 是**精灵页内**的 tile 号，图上标注的也是该页号（OAM 里直接可见的号）。
      不加 --sp 则取「背景页」（PPU $0000-$0FFF）。
原版调色板表在 PRG+0x01B4，其 8x4 索引值已由自研 6502 核运行 ROM 后读回
$3F00-$3F1F 逐字节确证（docs/06 §15.1），并落地为 Theme.NES_PALETTE，
由 tools/verify_theme_palette.py 在 ./run.sh --test 第四组中校验。
但**索引->RGB 的标准换算表本仓库未内置**（联网取表失败），故本脚本仍不做
原版配色还原，改用四色高亮，只为看清「同一造型的不同色槽 / 不同帧」。

CHR 偏移 = 16 + d[4]*16384 = 0x4010（头 `01 01 00 00` = 1×16KB PRG + 1×8KB CHR）。
两个 4KB 半页**不是镜像**（188/256 枚不同），由 tools/verify_chr_pages.py B1 钉住。
"""
import struct
import sys
import zlib

ROM = "assets/galaxian_nes.nes"

COL = [(40, 40, 48), (216, 60, 60), (240, 200, 60), (90, 150, 255)]

DIG = {
    '0': (0x7C, 0xC6, 0xCE, 0xD6, 0xE6, 0xC6, 0x7C),
    '1': (0x10, 0x30, 0x10, 0x10, 0x10, 0x10, 0x38),
    '2': (0x7C, 0xC6, 0x06, 0x0C, 0x18, 0x30, 0x7C),
    '3': (0x7C, 0xC6, 0x0C, 0x1C, 0x06, 0xC6, 0x7C),
    '4': (0x10, 0x30, 0x50, 0x70, 0xF0, 0x10, 0x10),
    '5': (0x7E, 0x40, 0x7C, 0x06, 0x06, 0xC6, 0x7C),
    '6': (0x1C, 0x20, 0x40, 0x7C, 0xC6, 0xC6, 0x7C),
    '7': (0xFE, 0x06, 0x0C, 0x18, 0x30, 0x30, 0x30),
    '8': (0x7C, 0xC6, 0xC6, 0x7C, 0xC6, 0xC6, 0x7C),
    '9': (0x7C, 0xC6, 0xC6, 0x7E, 0x06, 0x0C, 0x70),
}


def png(path, px, w, h):
    raw = b''.join(b'\x00' + px[y * w * 3:(y + 1) * w * 3] for y in range(h))

    def chunk(t, dd):
        c = t + dd
        return struct.pack('>I', len(dd)) + c + struct.pack('>I', zlib.crc32(c) & 0xFFFFFFFF)

    ihdr = struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', ihdr) + chunk(b'IDAT', zlib.compress(raw, 1))
                + chunk(b'IEND', b''))


def main():
    argv = [a for a in sys.argv[1:] if a != '--sp']
    sp = '--sp' in sys.argv[1:]          # 取第二个 4KB（PPU $1000 精灵页）
    lo, hi, out = int(argv[0]), int(argv[1]), argv[2]
    scale = int(argv[3]) if len(argv) > 3 else 6

    d = open(ROM, 'rb').read()
    chr_ = d[16 + d[4] * 16384:]
    if sp:
        chr_ = chr_[4096:]               # 背景页 $0000-$0FFF / 精灵页 $1000-$1FFF

    per = 16
    n = hi - lo
    rows = (n + per - 1) // per
    W = per * 8 * scale
    H = rows * (8 * scale + 14)
    px = bytearray(W * H * 3)

    def dot(x, y, c):
        if 0 <= x < W and 0 <= y < H:
            i = (y * W + x) * 3
            px[i], px[i + 1], px[i + 2] = c

    def num(x, y, v, c):
        for k, chx in enumerate(str(v)):
            m = DIG.get(chx)
            if not m:
                continue
            for r, mask in enumerate(m):
                for b in range(7):
                    if mask >> (6 - b) & 1:
                        dot(x + k * 5 + b, y + r, c)

    for idx, t in enumerate(range(lo, hi)):
        ox, oy = (idx % per) * 8 * scale, (idx // per) * (8 * scale + 14)
        b = chr_[t * 16:t * 16 + 16]
        for y in range(8):
            for x in range(8):
                v = ((b[y] >> (7 - x)) & 1) | (((b[8 + y] >> (7 - x)) & 1) << 1)
                for dy in range(scale):
                    for dx in range(scale):
                        dot(ox + x * scale + dx, oy + y * scale + dy, COL[v])
        num(ox + 1, oy + 8 * scale + 3, t, (215, 215, 225) if t % 2 == 0 else (150, 150, 160))

    png(out, px, W, H)
    print(f"{out}  {W}x{H}  tiles {lo}-{hi - 1}")


if __name__ == '__main__':
    main()
