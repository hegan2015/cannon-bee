#!/usr/bin/env python3
"""把 NES 小蜜蜂.nes 的 CHR 渲染成带 tile 编号的放大图，用于人工判定造型归属。

用法：python3 tools/render_chr.py <lo> <hi> <out.png> [scale]
配色不是原版 RGB（原版调色板表在 PRG+0x01B4，取值待核实），
这里用四色高亮是为了看清「同一造型的不同色槽 / 不同帧」。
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
    lo, hi, out = int(sys.argv[1]), int(sys.argv[2]), sys.argv[3]
    scale = int(sys.argv[4]) if len(sys.argv) > 4 else 6

    d = open(ROM, 'rb').read()
    chr_ = d[16 + d[4] * 16384:]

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
