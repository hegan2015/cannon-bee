# 大炮打蜜蜂（Galaxian 复刻）

一个用 **纯 Java（Java2D + Swing）** 从零实现的 Galaxian 复刻：无外部图片、
无音频素材，像素画与世界逻辑全部由代码生成。规则内核与渲染层严格分离，
所有玩法都能在**无头环境**下断言。

```
224×256 逻辑分辨率 · 46 只蜜蜂编队 · 单发子弹 · 旗舰俯冲与护卫
```

---

## 1. 环境要求

- **JDK 17 或更高**（`run.sh` 用 `javac --release 17` 编译）
- macOS / Linux / Windows 均可；无需 Maven / Gradle，无第三方依赖

---

## 2. 快速开始

```bash
cd cannon-bee

./run.sh            # 编译并启动游戏
./run.sh --test     # 只跑无头自测（规则 + 渲染），不弹窗
./run.sh --probe    # 导出诊断截图到 out/probe/
./run.sh --clean    # 清理 out/ 编译产物
```

> 窗口用最近邻放大（`Theme.SCALE = 3` → 672×768），拉大窗口只会让像素块变大，
> 不会糊。

---

## 3. 操作

| 按键 | 功能 |
| --- | --- |
| `←` `→` / `A` `D` | 左右移动（垂直固定） |
| `空格` / `J` / `K` | 开火（同屏仅 1 发，命中或飞出后才能再发） |
| `P` / `Esc` | 暂停 / 继续；标题态按 `Esc` 退出 |
| `Enter` | 开始 / 重开（单人局） |
| `2` | 开始 / 重开**双人轮流局** |
| `M` | 静音开关 |

**双人轮流**（按 `2` 开局）：

- 1P 用 `←` `→` 移动、`空格`（或 `K`）开火；2P 用 `A` `D` 移动、`J` 开火。
- 两人**各自计分**，HUD 按商业版排 `1UP` / `HI-SCORE` / `2UP` 三段，当前玩家的标签闪烁。
- **命数共享**，一次被击毁就换对方上场（世界不暂停），命耗尽才 GAME OVER。
- 奖励命按**两人合计分**判定（每 7000 分一命），命共享则进度也按合力算。

左右同时按住时，以**最后按下的方向**为准；松开后回退到仍按住的方向。
按住开火**不会**自动连发（受单发限制），松开再按才会重新尝试。

---

## 4. 玩法规则

- **编队 46 只**：2 旗舰 + 6 红 + 8 紫 + 30 蓝，固定槽位。
- **蜜蜂三态**：`FORMATION`（悬停，不开火）→ `DIVING`（俯冲、可开火、分数翻倍）
  → `RETURNING`（飞出后从顶部回归原槽位）。
- **计分**：蓝 30/60、紫 40/80、红 50/100；
  旗舰单独 150、带 1 护卫 200、带 2 护卫 300、护卫全灭后 800。
- **旗舰俯冲**最多带 2 只红蜂护卫；击落俯冲中的旗舰，其余俯冲者停火 2 秒。
- 剩余越少俯冲越频繁；**残局（≤2 只）全员连续俯冲**。
- 残局中旗舰超时未击落会**逃逸**，下一波旗舰数 +1（上限 10）。
- 3 条命，被撞或被弹击中掉一条；死亡后短暂无敌闪烁复位。
- **每 7000 分奖励一命**。

完整需求见 [`docs/01-requirements.md`](docs/01-requirements.md)。

---

## 5. 目录结构

```
cannon-bee/
├── run.sh                   编译 / 自测 / 启动
├── README.md                本文件
├── assets/galaxian_nes.nes  取证用 ROM 原件（供 tools/ 复现提取）
├── tools/
│   ├── gen_nes_tiles.py       ROM CHR → src/ui/NesTiles.java（可复现生成）
│   ├── render_chr.py          CHR 位图转储，人工核对 tile 形状（`--sp` 取精灵页）
│   ├── check_oam_dump.py      docs/evidence/play_state.txt 的自洽校验（docs/06 §13）
│   ├── extract_text_table.py  ROM 文本布局表抽取器（docs/06 §14）
│   ├── verify_theme_palette.py Theme.NES_PALETTE == ROM 0x01B4 起 32 字节
│   └── verify_chr_pages.py    CHR 双半页/字模映射一致性（docs/06 §15.6）
│                              ↑ 两个 verify_* 由 `./run.sh --test` 自动调用；
│                                其余四个（gen_nes_tiles / render_chr /
│                                check_oam_dump / extract_text_table）
│                                是文档结论的复现命令，需手工执行
├── docs/
│   ├── 01-requirements.md   需求与验收标准
│   ├── 02-prototype.md      交互原型说明
│   ├── 03-architecture.md   分层架构
│   ├── 04-detailed-design.md 详细设计（数据/算法/常量）
│   ├── 05-remake-cost-analysis.md 复刻成本对比（新建 vs 继续）
│   ├── 06-rom-findings.md   ROM 逆向取证结论（含负结论）
│   └── prototype/index.html 浏览器里可点的原型
└── src/
    ├── model/               规则内核，零 GUI 依赖（可无头断言）
    ├── audio/               程序化音效（方波合成，无音频文件）
    └── ui/                  Swing 窗口 / 渲染 / 输入 / NES 字模 / 最高分落盘
```

**分层约束**：`model` 不得 import `java.awt` / `javax.swing`，由自测强制校验。

---

## 6. 自测

`./run.sh --test` 跑五组无头自测，任何一条失败都会以非 0 退出：

| 组 | 内容 | 断言数 |
| --- | --- | --- |
| 规则内核 `model.SelfTest` | 需求 A1–A16 逐条断言，加 A17–A43 附加项（兵种差异、护卫贴身、入场飞入、低音节拍、双人轮流、自适应难度、开火提前量、侧翼交替等） | 220 |
| 渲染 `ui.UiSelfTest` | 离屏渲染像素断言（HUD 不压编队、配色可区分、暂停变暗、扫描线、F1 叠层不改状态、CHR 字模端到端墨量等） | 28 |
| 音频 `audio.AudioSelfTest` | 采样库渲染断言（44.1kHz/16-bit、非静音、无溢出、峰值合规、可复现） | 8 |
| ROM 常量一致性 `tools/verify_theme_palette.py` | `Theme.NES_PALETTE` 32 个调色板索引 == ROM 文件 `0x01C4` 起逐字节（源文件实时解析，非复制值） | 1 组 |
| CHR 双半页一致性 `tools/verify_chr_pages.py` | CHR 文件偏移、`$0000`/`$1000` 两半页非镜像、字模 `tile = ASCII − 48` 两页一致、造型 tile 墨点与 docs/06 §15.6 表一致、`4D/4E/4F` 整枚纯色填充（A3/A4/A5 为反面对照） | 21 |

```
PASS 220 / FAIL 0
UI PASS 28 / FAIL 0
AUDIO PASS 8 / FAIL 0
RESULT: PASS  8x4 共 32 个调色板索引逐字节一致（源文件实时解析）
PASS 21 / FAIL 0  [CHR 双半页]
```

第四组是 `tools/verify_theme_palette.py`：从 ROM 文件直接取 `0x01C4`（PRG+`0x1B4`）
起的 32 字节，与 `src/ui/Theme.java` 里**实时解析**出的 `NES_PALETTE` 逐字节比对。
它把 ROM 证据钉进构建流程——手改常量、换 ROM 都会立刻失败（已做负测试验证判据有效）。

第五组 `tools/verify_chr_pages.py` 沿用同一纪律：CHR 的 512 枚 tile 里，
前 256 枚（PPU `$0000` 背景页）与后 256 枚（PPU `$1000` 精灵页）**不是镜像**
（188/256 枚不同），而运行时 OAM 用的正是精灵页。此前多轮取证只在背景页做统计，
导致 docs/06 §15.3 的结论「从错误的页推出」——该组把分页事实、字模映射与造型 tile
墨点一并钉住。已做三组负测试（SP 页抹成 BG 镜像 / tile 43 横杠被抹 / 头 PRG 块数改 0）
均触发 FAIL 且非 0 退出，证明判据不是空判据。

---

## 7. 已知限制

以下能力被提及但 **v1 未实现**：

- 独立的 `SettingsPanel` 设置面板（当前用 `M` 键切换静音替代）
- 联机、排行榜

**已实现（早期文档曾标为未实现/不做，现已补齐）：**

- **CRT 扫描线滤镜** —— 窗口内默认开启；`Renderer#setScanlines(false)` 可关
- **`F1` 调试叠层** —— 显示 FPS / 实体数 / 状态 / 剩余数，不影响游戏状态
- **双人轮流模式** —— 按 `2` 开局，见 §3；两人各自计分、命数共享、被击毁即换人
- **HUD 用 ROM CHR 点阵字模** —— `src/ui/NesTiles.java` 由 `tools/gen_nes_tiles.py`
  从 `assets/galaxian_nes.nes` 逐字节生成；标签为 `1UP` / `HI-SCORE` / `2UP`
- **HUD 的行号取自 ROM 自己的文本布局表** —— CHR `$1583-$17FD` 是一段
  `2A row col tile…` 记录流（`tools/extract_text_table.py` 抽取，产物
  `docs/evidence/text_table.txt`）：row 3 同时挂着 `1UP`/`HI-SCORE`/`2UP` 三点同排，
  故标签基线 y=24（**有铁证**）；分数基线 y=32 是沿同一行距外推一格到 row 4，
  而**表里并无 row 4 记录**，属推断（docs/06 §14.4 分级说明）。
  **列**未对齐：表给 col 2/9/20，但 NES 可视区是否左右各裁 8 像素未证实

**未做到（缺证据，故不做，详见 [`docs/06-rom-findings.md`](docs/06-rom-findings.md)）：**

- **蜜蜂/旗舰/炮台造型仍是手绘**，不是 ROM 原图。已两次穷举检索证明 CHR 区
  （PPU `$0000–$1FFF`，即文件 `0x4010` 起的 8192 B / 512 tile；注意 **不是**
  `$2000–$3FFF`，那是 nametable 区）不存在可与固定造型区分配对的 tile，
  全部命中落在 ASCII 文本页（`tile = ASCII − 48`）。
  这 8KB 分两个 4KB 半页且**不是镜像**（188/256 枚不同）：前 4KB = 背景页 `$0000`、
  后 4KB = 精灵页 `$1000`，OAM 里的 tile 号对应文件内 **`+256`**。
  造型 tile 已按 `docs/evidence/play_state.txt` 的实测配对（含 hflip/vflip）
  在**精灵页**重查，仍无封闭轮廓（`4D-50` 上半 8×16 是整片纯色填充），负结论不变（docs/06 §15.6）。
  复查命令：`python3 tools/render_chr.py 69 97 /tmp/sp.png 4 --sp`（`hi` 是开区间，取 97 才含末块 tile `0x60`）。
  要拿到真值仍需运行时 dump
  shadow OAM（本 ROM 有两个源页：`$4014<=#$00` → `$0000–$00FF`，
  `$4014<=#$02` → `$0200–$02FF`，见 docs/06 §8）或人工比对实机截图。
- **关卡数 / 编队随关变化 / 计分数值未照 ROM 改动**：7 条文本流指纹反查全为伪命中
  （低熵数字撞名），不足以支撑改玩法。当前数值沿用 `docs/01` 的需求口径。

最高分保存在项目根目录 `.highscore`（纯文本一行整数，删除即重置）。
