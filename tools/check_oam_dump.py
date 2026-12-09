#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""校验 docs/evidence/play_state.txt 是否为可信的运行时 OAM 取证。

为什么需要这个检查：台账早期版本的验收命令只写 `test -s`，
结果放行了一个 768 字节全零的废文件（文件非空但毫无内容）。
本工具把「非空」升级为「内容自洽」，判据全部来自 2A03 硬件约束，
不是主观阈值：

  1. 存在 OAM 记录行（tile= 前缀），且活跃精灵数 >= 24；
  2. 每条记录的 attr 未用位 bit2-4 必须为 0
     ——随机数据/内存残留很难在几十条记录上全中，这是强自证；
  3. 出现 2x2 四联块（同一造型由 4 个 8x8 tile 拼成，
     即 Galaxian 系 NES 移植的手拼 16x16 精灵）；
  4. tile 号存在跨帧变化（动画），证明确实在跑逻辑而非静态残留；
  5. 精灵调色板行用到 >= 2 个（pal bit0-1）。

用法：python3 tools/check_oam_dump.py [证据文件路径]
退出码 0 = 全部通过。"""
import collections
import os
import re
import sys

DEFAULT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                       '..', 'docs', 'evidence', 'play_state.txt')
path = sys.argv[1] if len(sys.argv) > 1 else DEFAULT

if not os.path.exists(path):
    print('FAIL 证据文件不存在: %s' % os.path.relpath(path, os.getcwd()))
    raise SystemExit(1)

text = open(path).read()
recs = []
for m in re.finditer(r'tile=0x([0-9A-F]{2}) #\d+ y=([0-9A-F]{2}) x=([0-9A-F]{2}) '
                     r'attr=([0-9A-F]{2})', text):
    recs.append(tuple(int(g, 16) for g in m.groups()))

fails = []


def chk(name, ok, detail):
    print('  %-34s %s  %s' % (name, 'PASS' if ok else 'FAIL', detail))
    if not ok:
        fails.append(name)


print('== OAM 取证自洽性校验 (%s) ==' % os.path.relpath(path, os.getcwd()))
chk('记录可解析', len(recs) > 0, '%d 条' % len(recs))
chk('活跃精灵数 >= 24', len(recs) >= 24, '%d 条' % len(recs))

bad_attr = [a for (_, _, _, a) in recs if (a >> 2) & 7]
chk('attr 未用位 bit2-4 恒为 0', not bad_attr,
    '违例 %d 条' % len(bad_attr))

# 2x2 四联块：同一 y 差 8、x 差 8 的四条记录，tile 互不相同
pts = {}
for (t, y, x, a) in recs:
    pts.setdefault((y, x), []).append(t)
blocks = 0
for (y, x), ts in list(pts.items()):
    for dy in (0, 8):
        for dx in (0, 8):
            q = [(y + dy) % 256, (x + dx) % 256]
            if all(tuple(q) in pts for q in [(y, x), (y, (x + 8) % 256),
                                             ((y + 8) % 256, x),
                                             ((y + 8) % 256, (x + 8) % 256)]):
                cells = [pts[(y, x)], pts[(y, (x + 8) % 256)],
                         pts[((y + 8) % 256, x)], pts[((y + 8) % 256, (x + 8) % 256)]]
                flat = [t for group in cells for t in group]
                if len(set(flat)) >= 4:
                    blocks += 1
chk('存在 2x2 四联块(手拼 16x16)', blocks > 0, '%d 处' % blocks)

pal = set(a & 3 for (_, _, _, a) in recs)
chk('精灵调色板行 >= 2', len(pal) >= 2, '用到 %s' % sorted(pal))

seq_lines = re.findall(r'^\s+f\d+\s+活跃=\d+\s+tiles=(.*)$', text, re.M)
tilesets = set(l.strip() for l in seq_lines if l.strip())
chk('tile 集合跨帧变化(动画)', len(tilesets) >= 3,
    '%d 种组合 / %d 个采样' % (len(tilesets), len(seq_lines)))

tiles = set(t for (t, _, _, _) in recs)
chk('tile 非全零且离散度足够', len(tiles) >= 4, '不同 tile %d 个' % len(tiles))

print('')
if fails:
    print('RESULT: FAIL  (%d 项未过: %s)' % (len(fails), ', '.join(fails)))
    raise SystemExit(1)
counts = collections.Counter(t for (t, _, _, _) in recs)
print('RESULT: PASS  活跃 %d 条，tile 频次 top6: %s' % (
    len(recs), ' '.join('%02Xx%d' % (t, c) for t, c in counts.most_common(6))))
