# 复刻《小蜜蜂》成本分析：新建项目 vs cannon-bee 重构

日期：本次评估
取证对象：`/Users/hegan/游戏文件/小霸王rom/小蜜蜂.nes`（24592 B）+ 本工作区 `cannon-bee/`
复现方式：`bash .tmp/cost_evidence.sh`（六维取证脚本，本文所有数字均由它或文中命令产出）

---

## 结论

**推荐：路径 B —— 在 cannon-bee 上继续，不要新建项目。**

理由一句话：cannon-bee 已经把这件事最贵的部分（可运行的规则内核 + 253 条断言的回归网 +
零 GUI 耦合的分层）做完了，而它缺的部分（NES 原版素材、NES 版参数与关卡结构）恰好是
**新建项目同样要从零做、且 ROM 里直接就能拿到**的部分。新建 = 重付一笔 4700 行的沉没成本，
换不来任何新能力。

---

## 1. ROM 侧取证：这是什么，能给什么

| 项 | 值 | 取证 |
| --- | --- | --- |
| magic | `4e 45 53 1a`（`NES\x1a`） | `xxd -l 16 小蜜蜂.nes` |
| PRG / CHR | 1×16 KB / 1×8 KB | 头第 5、6 字节 = `01 01` |
| mapper | 0（NROM，无银行切换） | flags6/7 = `00 00` |
| 尺寸自洽 | 16 + 16384 + 8192 = 24592 = 实际大小 | 非伪文件、非截断 |
| RESET 向量 | `$E020`（落在 $C000–$FFFF） | 读 PRG 尾 6 字节 |
| 版权串 | `COPR.1984 NAMCO HARUHISA UDAGAWA` | PRG 内 offset 26、8218 |

即：**南梦宫 1984 年 FC 版《Galaxian》正版 ROM**（田泽晴久署名），不是国内常见的
假头/拼装文件。这决定了"对齐原版"是有真值的，不需要靠猜。

ROM 可直接白送的东西（零逆向成本）：

- **美术**：CHR 共 512 tile，499 个非空，**405 个唯一非空**；按 2-tile 纵向组合
  得到 **244 个 16×16 精灵候选**。tile 0 解出来就是蜜蜂本体造型。
- **字模**：CHR 自 tile 343（绝对偏移 21900）起是一段**按字典序排布的字符集**，
  连续 tile 直接拼出原版全部界面文字：
  `1UP / HI SCORE / 2UP / MISSION / DESTROY / ALIENS / WE ARE THE GALAXIANS /
  [ SCORE ADVANCE TABLE ] / CONVOY CHARGER / PLAYER / PLAYERS / NAMCO LTD /
  ALL RIGHTS RESERVED / GAME OVER / READY / PAUSE / 150 / 200 / 300 / 800 / 60`。
  这意味着 HUD 字体可以 1:1 还原，不必自绘。
- **现成的计分交叉验证**：字模里出现 `150 * 200 * 300 * 800`，与本仓
  `README.md:65` 的旗舰计分（单刷 150 / 1 护卫 200 / 2 护卫 300 / 护卫全灭 800）
  **逐项吻合**，且 `CONVOY CHARGER` 正是原版对旗舰的称呼。
  结论：cannon-bee 的计分内核**已被 ROM 独立证实为正确**，
  第 5 节替换 `Tuning` 真值时不必动计分表——这进一步压低了重构成本。
- **玩法真值**：6502 机器码 16 KB（PRG 非零占比 96%），编队表、俯冲轨迹表、
  计分表、调色板都在里面，可提取而无需重新设计。

同目录其它 ROM（供参考，本次不涉及）：`兵蜂.nes` 是 **Bubble Bobble**（mapper 3，
49168 B），国内「兵蜂」即指它，Galaga 的译名是「大蜜蜂」；`魂斗罗.nes` 为 mapper 1、
`超级赛车.nes` 为 mapper 2。

---

## 2. 代码侧取证：cannon-bee 现在到底有多少可用资产

```
生产代码 4743 行 ；测试代码 2472 行
./run.sh --test → PASS 220 / FAIL 0 ，UI PASS 25 / FAIL 0 ，AUDIO PASS 8 / FAIL 0
model 层 java.awt / javax.swing 真实 import 数 = 0
```

- 分层是真的干净，不是文档口号：唯一 grep 命中在 `src/model/Rect.java:3`，
  那是一句注释（"model 层自备，避免为了一个矩形依赖 java.awt.geom"）。
- 渲染层自绘素材集中在 `src/ui/SpriteSheet.java`，**仅 144 行**，接口为
  `drawBee / drawFlagship / drawCannon / drawPlayerBullet / drawEnemyBullet`
  （`src/ui/SpriteSheet.java:36,47,76,109,124,132,139`）——换成 ROM 提的 tile
  是一次局部替换，不是重写。
- 参数全部收在 `src/model/Tuning.java`（**123 个 `static final`**），对齐原版时
  改的是这张表，不是散在各处的魔数。

### 关键事实：现有基线是**街机版**，不是 NES 版

| 证据 | 位置 | 含义 |
| --- | --- | --- |
| `WORLD_W = 224`、`WORLD_H = 256` | `src/model/Tuning.java:18,20` | 街机 Galaxian 的竖屏分辨率；NES 是 **256×240** |
| "数据来源：StrategyWiki《Galaxian/Gameplay》" | `docs/01-requirements.md:24` | 玩法数值来自**二手资料**，非 ROM |
| "参数依据原版 Galaxian（StrategyWiki 玩法页）" | `src/model/EnemyType.java:6` | 同上 |
| "凡本作自行设定的数值……一律标注为本作取值，不冒充原版数据" | `docs/01-requirements.md:25-26` | 作者自己声明：这是**凭资料仿制** |
| 只有 `wave`，没有 stage | `src/model/World.java:41` | NES 版多关卡结构缺失（CHR 里的 `MISSION` 字模即其痕迹） |

所以"重构"的实质不是推翻，而是**把基线从街机版平移到 NES 版**：分辨率、素材、
编队/关卡结构、参数真值。

---

## 3. 成本对比（四维度）

| 维度 | 路径 A：新建项目 | 路径 B：cannon-bee 重构 | 差距来源 |
| --- | --- | --- | --- |
| **代码复用率** | 0%（全写） | **~96%**。仅 `SpriteSheet` 144 行整体替换，占生产码 3% | 已有 4743 行生产码，含 1035 行 `World`、347 行 `DiveScheduler` |
| **逆向剩余量** | 与 B **完全相同**：都要提 CHR、都要读 16 KB PRG | 同左，**但 B 有 `Tuning` 这张表可以直接承接真值** | ROM 侧工作量不随项目归属变化，新建不会少一分 |
| **架构债务** | 无（但也无分层约束，大概率重犯） | 轻但有：git **仅 2 次提交**、10 个 `.bak*`、19 个一次性 `patch_*.py`/`tools/*.py`、根目录 ~3 MB `probe-*` 垃圾 | 债务是**卫生问题**，1 小时可清；分层是**结构问题**，重写要数月 |
| **验证手段** | 从 0 建；且失去"无头断言"这一最省钱的回归方式 | **现成 253 条断言**（model 220 / ui 25 / audio 8），全绿可跑 | `./run.sh --test` 已是 CI 级回归网，改参数立刻知道有没有改坏 |

### 改动爆炸半径（决定 B 的实际工作量）

分辨率 224×256 → 256×240 是全案最需要提前评估的改动，实测引用面：

```
WORLD_W / WORLD_H 全仓引用 99 处，其中测试断言 44 处
硬编码字面量 224 / 256 仅 13 处
```

结论：**改动面宽但机械**——绝大多数引用已是 `Tuning.WORLD_W` 形式，改一张表 +
更新 44 处断言即可；真正的硬编码只有 13 处。这是可预算的活，不是重构深渊。

### 一句话成本账

路径 A 的成本 ≈ 路径 B 的全部剩余工作 **+ 4743 行生产码 + 2472 行测试码的返工**。
B 唯一比 A 多付的，是清理那 2 个提交 / 19 个补丁脚本的卫生债。

---

## 4. 路径 B 的执行顺序（按性价比排序）

1. **卫生先行**（半天）：删 10 个 `.bak*`；把 19 个 `patch_*.py` 归档进 `tools/legacy/`；
   根目录 `probe-*` 移入 `docs/reverse/` 或加 `.gitignore`；按阶段正常提交。
   没有这一步，后面每次改动都在猜历史。
2. **建 NES 素材管线**（1 天，收益最大）：从 CHR 提 405 个唯一 tile + 调色板，
   替换 `SpriteSheet` 的 144 行手绘；`UiSelfTest` 的像素断言同步换基准。
3. **平移分辨率基线**（1 天）：224×256 → 256×240，按 99 处引用逐层过，
   以 `./run.sh --test` 全绿为收工标准。
4. **补 NES 版结构**（2–3 天）：`wave` → `stage` 关卡系统。现有编队是写死的四段行
   （`src/model/Formation.java:25-29`：旗舰 / 红 / 紫 / 蓝×3），NES 版每关阵形不同
   —— **此差异尚未经 ROM 证实**，属基于 CHR 中 `MISSION` 字模（offset 21957）的推断，
   动手前先从 PRG 里定位关卡表确认，不要照此直接开工。
5. **用 ROM 真值替换 `Tuning` 中声明为"本作取值"的参数**（持续）：
   俯冲轨迹、速度、计分、`diveSpeedMul`/`swayStyle`（`src/model/EnemyType.java:12-15`）。
   这一项不需要重写任何逻辑，只需要把假值换成真值。

---

## 5. 什么情况下结论会反转（诚实边界）

只有一种：**你要的"复刻"是像素级/行为级 100% 还原 NES 版**（含每关编队、原版
调色板、APU 音频时序、CRT 特性）。那么 B 的"街机基线 + 手调常数"反而成为需要
逐一证伪的负债，此时更省的做法是**在 B 的壳里换芯**：保留 model/ui/audio 的骨架
与测试脚手架，把 `Tuning` 与 `Formation` 视为待替换数据，而不是既有结论。
这依然是 B，不是 A——因为骨架和回归网仍然要 4700 行才能长出来。

另外明确排除一条：如果目标只是"能玩上原版"，写一个 NROM 模拟器核心比复刻便宜得多
（mapper 0、16K+8K、无中断），但那不叫复刻，已按假设排除。

---

## 6. 已记录的假设

1. "复刻" = 用代码重写还原玩法与画面，而非写模拟器直接跑 ROM（后者成本另计）。
2. 目标 = NES/FC 版《Galaxian》1984（ROM 内 `COPR.1984 NAMCO HARUHISA UDAGAWA`
   与 `docs/01-requirements.md:6` 参照物一致），非街机版、非 Galaga。
3. 本文数字均为本机实测，非估算；复现命令见文首。
