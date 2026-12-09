#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""用外部独立 oracle（上游 InfoNES 核心）生成玩法态 OAM 取证文件。

产出：docs/evidence/play_state_external.txt
验收：python3 tools/check_oam_dump.py docs/evidence/play_state_external.txt

为什么需要这个文件（背景）
    docs/06 §10/§11/§14.12/§15.6 已把「静态考古」与「自研核零安装」两条路线
    关闭为负结论。要判定造型 tile→兵种配对，必须拿到真实模拟器运行时 dump。
    本机无 brew / 无 SDL2，故改用上游 InfoNES 核心（CPU/PPU/APU 全为上游代码，
    本地只写系统层）编译成 headless CLI 取证，见 tools/oracle/build.sh。

与 docs/evidence/play_state.txt 的关系
    后者由自研核 .tmp/nes_vm.py 产出；本文件由上游 InfoNES 产出。
    两者是**互相独立的实现**，tile 编号/四联块存在性一致即构成交叉确认。

边界（必读，勿越界引用）
    * 上游 core 报 PPU_R0=0x90。按 NES 标准位定义 bit3=R0_SP_ADDR、
      bit4=R0_BG_ADDR，应解读为 SP=$0000 / BG=$1000；
      而 docs/06 与项目记忆记载「$2000=0x90 → 精灵基址 $1000」。
      **两者相反，本文件不裁定谁对**，页归属须另行取证。
      因此本文件的结论只到「tile 编号与四联块结构」这一层，不含页归属。
    * 运行时 $3F00 组1 = 0F 30 11 27，而 Theme.NES_PALETTE 组1 = 0F 16 11 27。
      **此差异未验证**（可能是标题态/玩法态差异，也可能是某一侧错误）。
    * 本文件的渲染/解析侧是自研工具，按项目纪律不能单独作为结论依据；
      它只负责把上游 core 的内存如实抄出。

用法：
    sh tools/oracle/build.sh                     # 先编译 oracle
    python3 tools/oracle/gen_external_oam_evidence.py
"""
import os
import re
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
BIN = os.path.join(ROOT, '.tmp', 'oracle', 'nesdump')
ROM = os.path.join(ROOT, 'assets', 'galaxian_nes.nes')
OUT = os.path.join(ROOT, 'docs', 'evidence', 'play_state_external.txt')

# Start 按下后再采样，确保已进入玩法态。位定义（NES 标准，与 ctr_verify.py 一致）：
# bit0=A 1=B 2=Select 3=Start 4=Up 5=Down 6=Left 7=Right
PAD = '300:08,320:00'
FRAMES = [200, 500, 800, 1100, 1400, 1700, 2000]


def parse_blocks(path):
    """把 dump 文本里的 hex 块解成 {label: bytes}。"""
    blocks = {}
    cur = None
    with open(path) as f:
        for line in f:
            m = re.match(r'^  ([0-9A-F]{4}):((?: [0-9A-F]{2})+)\s*$', line)
            if m:
                if cur is not None:
                    blocks.setdefault(cur, []).extend(
                        int(x, 16) for x in m.group(2).split())
                continue
            if line.startswith('#') or not line.strip():
                cur = None
                continue
            cur = line.strip()
            blocks.setdefault(cur, [])
    return blocks


def sp_palette(blocks):
    for k in blocks:
        if k.startswith('SPRRAM (live PPU OAM'):
            return blocks[k]
    raise SystemExit('dump 里找不到 SPRRAM 块')


def palette(blocks):
    for k in blocks:
        if 'palette' in k and k.startswith('PPURAM'):
            return blocks[k]
    return []


def header_of(path, key):
    with open(path) as f:
        for line in f:
            if line.startswith('# ') and key in line:
                return line.rstrip()
    return ''


def main():
    if not os.path.exists(BIN):
        raise SystemExit('缺少 %s，先跑 sh tools/oracle/build.sh' % BIN)

    md5 = subprocess.run(['md5', '-q', ROM], capture_output=True, text=True)
    rom_md5 = md5.stdout.strip() if md5.returncode == 0 else 'n/a'

    dumps = []
    for f in FRAMES:
        prefix = os.path.join(ROOT, '.tmp', 'oracle', 'ext%d' % f)
        r = subprocess.run([BIN, ROM, '--frames', str(f), '--pad', PAD,
                            '--out', prefix], capture_output=True, text=True)
        if r.returncode != 0:
            raise SystemExit('nesdump 失败 f=%d: %s' % (f, r.stderr[-400:]))
        blocks = parse_blocks(prefix + '.txt')
        dumps.append((f, sp_palette(blocks), palette(blocks),
                      header_of(prefix + '.txt', 'PPU_R0')))

    lines = []
    lines.append('# 运行时 OAM 取证（自动生成，勿手改）')
    lines.append('# 产出者：tools/oracle/gen_external_oam_evidence.py')
    lines.append('# 采集端：上游 InfoNES 核心（Apache-2.0）+ 本地 headless 系统层，')
    lines.append('#         见 tools/oracle/build.sh 与 tools/oracle/headless.cpp。')
    lines.append('#         CPU/PPU/APU/mapper 为上游代码未改；本地只写系统钩子。')
    lines.append('# ROM assets/galaxian_nes.nes md5 %s' % rom_md5)
    lines.append('# 命令：%s assets/galaxian_nes.nes --frames <N> --pad %s' % (
        os.path.relpath(BIN, ROOT), PAD))
    lines.append('#')
    lines.append('# 【边界声明，勿越界引用】')
    lines.append('#  1) 本文件不裁定精灵页归属。上游 core 报 PPU_R0=0x90，按 NES 标准')
    lines.append('#     bit3=SP / bit4=BG 应为 SP=$0000、BG=$1000；而 docs/06 与记忆记')
    lines.append('#     为「$2000=0x90 → 精灵基址 $1000」。两者相反，须另行取证。')
    lines.append('#  2) 运行时 $3F00 组1 = 0F 30 11 27，Theme.NES_PALETTE 组1 = 0F 16 11 27，')
    lines.append('#     该差异未验证，不得据此改 Theme。')
    lines.append('#  3) 结论只到「tile 编号与四联块结构」这一层，不含造型语义配对。')
    lines.append('#')
    lines.append('# 与 docs/evidence/play_state.txt（自研核 .tmp/nes_vm.py 产出）')
    lines.append('# 是两套独立实现，tile 编号一致即构成交叉确认。')
    lines.append('')

    if dumps:
        lines.append(dumps[0][3] if dumps[0][3] else '# PPU_R0 未取得')
        lines.append('PPU_R0=0x90 的解读存在争议，见上方边界声明第 1 条。')
        lines.append('')

    # 逐帧 tile 集合（check_oam_dump.py 的动画判据读取这些行）
    lines.append('== 逐帧精灵 tile 集合（变化即动画）==')
    for f, sp, _pal, _h in dumps:
        tiles = []
        active = 0
        for s in range(64):
            y, tile, attr, x = sp[s * 4:s * 4 + 4]
            if y == 0 and x == 0:
                continue
            active += 1
            tiles.append(tile)
        uniq = sorted(set(tiles))
        lines.append('  f%-6d 活跃=%d  tiles=%s' % (
            f, active, ' '.join('%02X' % t for t in uniq)))
    lines.append('')

    # 逐条精灵记录：只取含 2x2 四联块最多的那两帧，避免同坐标多帧混叠
    best = []
    for f, sp, _pal, _h in dumps:
        pts = {}
        for s in range(64):
            y, tile, attr, x = sp[s * 4:s * 4 + 4]
            if y == 0 and x == 0:
                continue
            pts.setdefault((y, x), []).append(tile)
        blocks = 0
        for (y, x) in pts:
            q = [(y, (x + 8) % 256), ((y + 8) % 256, x), ((y + 8) % 256, (x + 8) % 256)]
            if all(k in pts for k in q):
                flat = pt_flat(pts, y, x)
                if len(set(flat)) >= 4:
                    blocks += 1
        best.append((blocks, f, sp))
    best.sort(reverse=True)
    chosen = [b for b in best if b[0] > 0][:2]

    lines.append('== 逐条精灵记录（含 2x2 手拼 16x16 四联块的帧）==')
    for blocks, f, sp in chosen:
        lines.append('-- f=%d 四联块 %d 处 --' % (f, blocks))
        for s in range(64):
            y, tile, attr, x = sp[s * 4:s * 4 + 4]
            if y == 0 and x == 0:
                continue
            lines.append(
                '  tile=0x%02X #%d y=%02X x=%02X attr=%02X pal=%d unused=%d %shflip %svflip pri=%d'
                % (tile, s, y, x, attr, attr & 3, (attr >> 2) & 7,
                   'H' if attr & 0x40 else '-', 'V' if attr & 0x80 else '-',
                   1 if attr & 0x20 else 0))
        lines.append('')

    # 调色板快照
    if dumps:
        pal = dumps[-1][2]
        if pal:
            lines.append('== PPU $3F00-$3F1F（运行时 palette，未裁定与静态表的差异）==')
            for i in range(0, 32, 16):
                lines.append('  %04X: %s' % (0x3F00 + i,
                                             ' '.join('%02X' % b for b in pal[i:i + 16])))
            lines.append('')

    with open(OUT, 'w') as fh:
        fh.write('\n'.join(lines) + '\n')

    print('wrote %s (%d 行)' % (os.path.relpath(OUT, ROOT), len(lines)))
    print('verify: python3 tools/check_oam_dump.py %s'
          % os.path.relpath(OUT, ROOT))


def pt_flat(pts, y, x):
    out = []
    for dy in (0, 8):
        for dx in (0, 8):
            out.extend(pts[((y + dy) % 256, (x + dx) % 256)])
    return out


if __name__ == '__main__':
    main()