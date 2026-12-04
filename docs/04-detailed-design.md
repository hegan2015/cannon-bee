# 大炮打蜜蜂 · 详细设计

本文是 `03-architecture.md` 的下沉：架构讲「谁负责什么」，本文讲「具体怎么算」。
所有数值的**唯一出处**是 [`Tuning.java`](../src/model/Tuning.java)，本文只解释其含义，
不复制成第二份可调参数。

---

## 1. 分层与依赖方向

```
ui ──只读查询──▶ model
ui ──写入────▶ Input（值对象）
model ──事件队列──▶ ui（GameEvent，UI 拉取后播音效）
```

- `model` 不 import `java.awt` / `javax.swing`，由 `SelfTest` 遍历源文件断言。
- 渲染层只能读 `World` 的查询方法，不能反向写实体；玩家的操作只能经 `Input` 进入。
- 音效从 `World.drainEvents()` 拉取，UI 每帧消费一次，逻辑层不直接触达音频设备。

---

## 2. `World` 状态一览

`World` 是唯一可变状态容器，字段分四组：

| 组 | 字段 | 说明 |
| --- | --- | --- |
| 生命周期 | `state`、`lives`、`wave` | 顶层状态机、命数、波次 |
| 实体 | `player`、`formation`、`enemies`、`enemyBullets`、`effects` | 编队槽位表与实体集合 |
| 计分 | `scores[2]`、`activePlayer`、`twoPlayer`、`hiScore`、`nextLifeAt` | 双人各自计分（单人只用 `scores[0]`），最高分在内存、落盘在 UI 层 |
| 计时器 | `globalTime`、`invuln`、`respawnTimer`、`flagshipSilence`、`waveBanner`、`escapeTimer` | 全部按秒计 |

确定性：`World(long seed)` 注入 `Rand`（自写 LCG），
同一 seed + 同一串输入 = 完全相同的轨迹与分数（需求 §7.2，自测 A16 验证）。

---

## 3. 主循环 `step(dt, input)` 的九阶段

`GameState.PLAYING` 下每帧按固定顺序执行，顺序本身是设计的一部分：

1. `updatePlayer` — 移动与开火尝试
2. `updatePlayerBullet` — 推进、出界释放、命中判定
3. `updateDiveScheduler` — 决定谁脱队
4. `updateEnemies` — 各状态机推进 + 俯冲中开火
5. `updateEnemyBullets` — 推进与出界回收
6. `updateCollisions` — 玩家 vs 敌机/敌弹
7. `updateWave` — 清场推进 / 旗舰逃逸计时
8. `updateBonusLife` — 跨 7000 分加命
9. `updateEffects` — 爆炸粒子

**先处理子弹再调度俯冲**：子弹命中后敌人立即 `DEAD`，调度器看到的存活数是「本帧之后」的，
不会挑到刚被打死的目标。`RESPAWNING` 状态下只跑 4/5/7/9，玩家不参与碰撞——
避免死亡延迟期间被「看不见的第二次判定」连击。

---

## 4. 关键算法

### 4.1 俯冲调度（`DiveScheduler`，需求 C12）

三个独立规则决定节奏：

**间隔** `gapFor(alive)` —— 剩余越少越密：

| 剩余 | >30 | 20–30 | 10–20 | 3–10 | ≤2 |
| --- | --- | --- | --- | --- | --- |
| 间隔(s) | 1.8 | 1.3 | 0.9 | 0.6 | 0.25 |

**同屏上限** `diveCapFor(alive, wave)` —— 取「按波次」与「按剩余」两者**较大**的一个，再封顶：

```
byWave  = min(DIVE_CAP_MAX(4), DIVE_CAP_BASE(2) + max(0, wave-1) / DIVE_CAP_WAVE_STEPS(3))
byAlive = alive < DIVE_CAP_THRESHOLD(20) ? DIVE_CAP_LATE(3) : DIVE_CAP_NORMAL(2)
cap     = min(DIVE_CAP_MAX, max(byWave, byAlive))
```

取**大**不是随手：原版 `$1352-$135E` 的出击槽位数只由难度决定、与剩余数量无关；
若取小，满编高波次会被 `byAlive=2` 压回 2，这条机制等于没做（实测改前 w1 / w10 都是 2）。

**挑谁** `pickCandidate`：以 `FLAG_DIVE_CHANCE = 0.2` 的概率优先挑旗舰，否则从普通蜂里挑
（旗舰是护卫来源，C9）。普通蜂的挑选规则有两条：

- **只管本侧（#2 侧翼交替）** `pickFlank`：每次取当前出击侧（`attackFromRight`）的 x 极值那一簇，
  挑完翻转 `attackFromRight`。原版 `ALIENS_ATTACK_FROM_RIGHT_FLANK`（`$136F`/`$1426`）——
  玩家看到的是「左边出一只、右边出一只」的来回，而不是全屏随机冒头。
- **旗舰在场只派蓝/紫（#6）**：编队里还有旗舰时，候选池只留 `BLUE`/`PURPLE`；**旗舰死尽**才轮到红蜂。
  原版 `$138A` 读 `HAVE_ALIENS_IN_TOP_ROW` 决定扫描起始行，没有旗舰才从 `$13BD` 的红蜂行走。
  红蜂在旗舰存活时是护卫，单独出击会抽走 C9 的护卫来源。

**受惊禁离队（#4）**：`DiveScheduler.noteFlagshipKilled()`（`World.java:854` 在击落俯冲中旗舰时调）把 `shockTimer` 置 `SHOCK_SECONDS(240 帧 = 4s)`，
期间不再发起新的俯冲（原版 `ALIENS_IN_SHOCK_COUNTER = $F0` + `HANDLE_SHOCKED_SWARM @ $1688`）。
两个必要细节：计时**只在场上没有俯冲者时**递减（原版 `$169E`），否则刚击落旗舰那一刻场上还有
别的俯冲蜂，计时永远不走；`alive <= SHOCK_BYPASS_ALIVE(3)` 时直接旁路——残局本来就要全员压上，
再禁离队会让玩家干等 8 秒。这条与既有的 `flagshipSilence`（停火）**是两件事**，代码里分开。

**残局特判**：`alive <= ENDGAME_THRESHOLD(2)` 时跳过计时器，所有非旗舰敌人立刻一起俯冲。
**旗舰被刻意排除在残局连续俯冲之外**——否则它一归队就再次俯冲，`ESCAPE_TIMEOUT`
永远累计不到 12s，旗舰就永远逃不掉（C14 会失效）。这是调度器里唯一的「例外面」。

### 4.2 护卫征召（需求 C9）

旗舰 `startDive` 时，从编队里的红蜂选最多 `MAX_ESCORTS(2)` 只：

- 旗舰记录 `escorts = n`、`escortsAtDive = n`（起飞时数量，供 800 档判定）。
- 每只护卫 `escortOwner` 反向指向旗舰；护卫被击落时给旗舰 `escorts--`。
- 旗舰离场/归队时清空 `escortOwner` 反向引用，防止误扣。

### 4.3 俯冲轨迹（`DIVING`）

水平位移分两段，分界线是「离队弧走完没有」（`arcFrame < ARC_DX.length`）：

**第一段（前 48 帧 ≈ 0.8s）：照抄原版 $1E00 弧表**

```
x += ARC_DX[arcFrame] * ARC_SPEED * dt   // ARC_SPEED=60px/s，一对=1/60s
arcFrame++;
x = clamp(x, 0, WorldW)                  // 贴边截断
```

这段**不追玩家**——原版离队就是先画一段不讲理的弧，玩家看到「先拐出去
再扑下来」就是这个。表 48 对全部 -1/0/+1，累计第 24 对偏 16px，第 48 对
回到 -2px（`Tuning.ARC_DX` 注释有完整推导）。

> **已知偏差（待拍板）**：`$1E00` 表每帧是 `(纵向, 横向)` 一对，纵向累计
> -16px 再回 -2px、横向单调累计 +32px（方向由 `ArcClockwise` 决定正负，
> 见 `probe-galaxian.asm:6942-6948` 与 `$0D84`/`$0DAB`）。本作只取了纵向
> 分量，且用在**横向**上——即当前画出的横向甩弧，是借用原版纵向曲线；
> 原版那 32px 横向漂移没有实现。

**第二段（弧走完后）：追尾**

```
amp  = min(SWAY_AMP, |player.x - e.x| * HOME_PULL * SWAY_HOME_RATIO) * swayScale * type.swayStyle()
sway = sin(diveTimer * SWAY_FREQ + divePhase) * amp * dt   // 左右摆动，幅度受距离约束
home = (player.x - e.x) * HOME_PULL * dt                   // 朝玩家收拢
x += sway + home
```

- 摆动幅度受距离约束：靠近玩家时自动衰减，避免正弦反向半周把敌人推离玩家。
- `HOME_PULL = 0.9` 决定「躲不躲得掉」，是可玩性的核心旋钮。
- 垂直速度 `DIVE_BASE_SPEED + DIVE_SPEED_PER_WAVE*wave`，再乘 `waveSpeedMul(wave)`。
  `waveSpeedMul = min(1 + 0.06*(wave-1), 1.8)` —— 封顶 ×1.8，防止后期快到不可玩（§3.7）。
  越过 `DIVE_RUSH_Y`（玩家上方 72px）后再乘 `DIVE_RUSH_MUL = 1.6`，即原版
  `$0E6B-$0E74` 的「接近玩家水平面时步进从 1px 提到 1~2px」——最后一刻扑脸。
  自测 A35 用同一只蜜蜂在线上下各走一帧的位移比钉住这一档。
- 开火要**同时**满足四条（C5/C7/C11 + A①）：
  1. `DIVING` 且 `flagshipSilence <= 0`；
  2. `y ∈ (ENEMY_FIRE_Y_NEAR, ENEMY_FIRE_Y_LIMIT)`——可开火纵深带，带宽 54px；
  3. `|e.x - aimPoint()| <= enemyAimTolerance(存活比例)`——横向对准玩家；
  4. `fireTimer <= 0`——连发间隔。**首发不受它限制**：`DiveScheduler.startDive`
     起飞时把 `fireTimer` 清零。

  `aimPoint()` = 玩家当前 x + `playerVx × AIM_LEAD_SEC(0.12s)`，偏移上限
  `AIM_LEAD_MAX = 10px`（B⑤）：玩家在动时瞄他「将要到」的位置，否则子弹永远
  落在他刚才的位置，横移就能无条件躲开。`playerVx` 用**实测位移/dt** 计算
  （`World#updatePlayer`），贴边被夹紧时自然归零，不会凭空给出速度。

  第 3 条的容差取 16px 是实测校准的结果，不是拍脑袋：取「玩家命中半宽 5 +
  弹半宽 1 = 6px」时每发必中，但俯冲进带那一刻平均还离玩家 41~46px，整段俯冲
  只有 3%~15% 能有任意一帧进到 6px 内，等于把开火关掉（60 秒 0~2 发）。取 16px
  后 30%~37% 的俯冲能开火（6~8 发/分钟），偏得多的那几发会擦身而过——是压制，
  不是必中。第 4 条同理：冷却只在俯冲中递减、初值 0.9~1.6s 比「起飞到进带」还长，
  不清零就会与第 3 条永不重叠。两处实测均由 `probe/AimProbe`、`probe/AiProbe` 复现。

**中段翻跟头（#3，原版 `$0F79` 判空间 / `$0FA3` 判左右）**

弧走完、`y ∈ (LOOP_MIN_Y=PLAYER_Y-32, LOOP_MAX_Y=PLAYER_Y-16)`（整条带压在玩家头顶正上方）、
且它**不是护卫**（`escortOwner == null`，护卫得贴着旗舰）时，才在**起飞抽签**抽中时起翻。

概率 `loopChance(wave)` 随波次递增：第 1 波 `0.30`，每多一波 `+0.08`，第 7 波起封顶 `0.75`。

> **抽签必须在起飞时做，不能在起翻判定里每帧掷骰子。** 早先的写法是
> `rand.next() < LOOP_CHANCE` 嵌在每帧都跑的 DIVING 分支里，蜜蜂要在带内待十几帧，
> 于是「30%」被累积成「必然翻」：`probe/LoopRateProbe` 实测 150 段强制俯冲里
> **150 次起翻（100%）**，第 5 波 149/150。概率常量完全失效，玩家看到的是
> 「每只俯冲的蜜蜂都在转圈」。改为起飞时在 `DiveScheduler#startDive` 抽一次签、
> 结果存进 `Enemy#loopPlanned` 后，比例才等于概率（实测第 1 波 31%、第 5 波 62%）。
> 抽签走**独立的随机流**，不与「谁俯冲、何时俯冲」共用，避免一次装饰性改动
> 平移整局轨迹。

> 这条带也一路下压过：先在屏幕中部 `[96, WORLD_H-96]`（起翻点离玩家 106px，
> 圈飘在半屏高处），再收到玩家上方 51px，最终压到 `[PLAYER_Y-32, PLAYER_Y-16]`，
> 实测起翻点离玩家约 31px（中心到中心）、蜜蜂底边离机顶约 20px——贴着机头翻过去。
> 均由 `probe/LoopRateProbe` 复现。

整段是半径 `LOOP_RADIUS = 16`、时长 `LOOP_DURATION = 0.8s` 的完整圆周（`World#updateLoop`）：

```
loopAngle += (2π / LOOP_DURATION) * dt
nx = cx + sin(a) * R
ny = cy - (1 - cos(a)) * R        // 先上拱再落回
```

`loopDir` 取玩家所在侧（`player.x < e.x ? -1 : 1`），是「朝玩家翻」而非随机方向。
`loopAngle > 0` 本身就是「正在翻」的标记，翻完回到圆心继续下扑。
**每段俯冲最多翻一次**：`startDive` 清零 `loopAngle`/`loopDone`，否则一只蜂能无限原地转圈不下来。
自测 A42 钉住「先升高 → 回到起点 → 标记 done」。

**纵向支点偏置（#5，近似原版 `PivotYValueAdd`）**

```
pivot = 1.0 + (player.x < e.x ? -1 : 1) * PIVOT_Y_BIAS(0.15)
y += DIVE_BASE_SPEED * ... * rush * pivot * dt
```

玩家在蜜蜂**右侧**（`player.x > e.x`）时下沉更快，在**左侧**时先横向拉开再下来。
幅度有界（±15%）且左右对称，不改难度量级——只是把「每条俯冲都一样的匀速」去掉。
自测 A42 用左右各一只、同一帧的位移比较：`dl > dr`。

### 4.4 回归（`RETURNING`，需求 C6）

飞出屏幕（下/左/右越界 ±20/30px）后：位置重置到顶部、状态转 `RETURNING`，
然后逐帧朝原槽位直线飞行，`dist < RETURN_EPS(3)` 即归位并转回 `FORMATION`。

- 归位时累计 `sortieCount`、重置 `escorts`（`escortsAtDive` 归零），并清掉指向它的
  `escortOwner`。`fireTimer` 不在这里重置——它由 `startDive` 在起飞时清零（§4.3）。
- 若原槽位已被清空（`s == null || s.isEmpty()`），这只蜜蜂直接判 `DEAD`。

### 4.5 逃逸与累加（需求 C14）

- 仅当 `alive <= ESCAPE_REMAIN_THRESHOLD(3)` 且编队里仍有旗舰时，`escapeTimer` 开始累计。
- 累计到 `ESCAPE_TIMEOUT(12)` 秒，编队中的旗舰转 `ESCAPING`，以 `ESCAPE_SPEED` 向上飞离。
- 飞出顶部（`y < -40`）→ `DEAD` + 清槽位 + `flagshipsNextWave = min(MAX_FLAGSHIPS, +1)`。
- `flagshipsNextWave` 是**跨波次**状态，`startGame` 时重置为 `BASE_FLAGSHIPS(2)`。

### 4.6 计分（`Scoring`，需求 C8/C10）

分值在**击落瞬间**结算，所以「先打护卫、再打旗舰」能拿最高档 800。旗舰四档判定：

| 条件 | 分值 |
| --- | --- |
| 编队中被击落 | 60 |
| 俯冲、`escorts == 2` | 300 |
| 俯冲、`escorts == 1` | 200 |
| 俯冲、`escorts == 0` 且 `escortsAtDive == 2`（起飞带 2 个，都被打掉） | **800** |
| 俯冲、`escorts == 0` 其它（单飞） | 150 |

普通蜂：编队蓝/紫/红 = 30/40/50，俯冲中翻倍 = 60/80/100。逻辑与常量分离在 `Scoring`。

### 4.7 碰撞与判定盒

- 所有实体用 `Rect` 轴对齐盒相交判定。
- 玩家判定盒 `PLAYER_HIT_W×PLAYER_HIT_H = 8×6`，远小于机身 16×12——
  保留原版「擦边侥幸」的手感，不至于冤枉。
- 无敌（`invuln > 0`）或 `RESPAWNING` 时跳过全部玩家碰撞。
- `ESCAPING` 的旗舰不参与碰撞（它已离场）。

### 4.8 奖励命（需求 C16）

`while (score >= nextLifeAt) { lives++; nextLifeAt += 7000; }` —— 用 `while` 而非 `if`，
保证一次性跨越多个 7000 的极端情形也不会漏发。

### 4.9 波次推进（需求 C13）

清场判定**只看槽位**（`formation.isCleared()`）：俯冲/回归中的敌人仍占着槽位，
因此不会在敌人还在飞时误判清场。清空 → `wave++` → `beginWave(false)` 重建编队。

---

## 5. 常量与「原版 / 本作」的边界

| 类别 | 出处 | 是否原版数据 |
| --- | --- | --- |
| 编队构成 46 只 | `Tuning.BASE_TOTAL` | **原版**（C2） |
| 计分表 | `Scoring` + `Tuning.SCORE_*` | **原版**（C8/C10） |
| 尺寸、速度、间隔、时长、俯冲曲线 | 其余 `Tuning` 常量 | **本作取值**，已在需求 §4 声明 |

改任何数值只动 `Tuning`，不要在别处写死。

---

## 6. UI 层实现要点

### 6.1 固定步长 + 累加器

`GamePanel` 以 ~16ms 的 `Timer` 触发，但逻辑固定按 `STEP = 1/60` 秒推进：
真实流逝时间进 `accumulator`，每满一个 `STEP` 就走一步，单帧最多补 `MAX_CATCHUP = 5` 步。
这样 60Hz / 120Hz 显示器下手感一致，掉帧也不会「物理漏算」；系统休眠后不会瞬间补算海量步数。

### 6.2 输入映射

- 方向键用 `InputMap/ActionMap` 绑定，避免被 Swing 焦点遍历吃掉；字母键走 `KeyListener`。
- 左/右各有两条来源（`←`/`A`、`→`/`D`），用**独立布尔**分别记录，取并集，
  避免「按 ← 再按 A 松 A 把 ← 也清了」。
- 左右同时按住时以**最后按下的方向**为准（`lastMoveDir`），符合需求 §3.9。
- 开火键 `空格/J/K` 同理取并集；单发限制在内核，UI 只管传意图。

### 6.3 音效

`SoundSynth` 直接合成方波/噪声（无音频文件）；无音频设备时 `available()==false` 全部空转。
`SoundPlayer` 用单线程执行器异步播放，**绝不阻塞主循环**（`SourceDataLine.write` 是阻塞调用）。
`M` 键调用 `toggleMute()`，静音后 `submit` 直接返回，切换即时生效。

**事件集对齐原版**：依据 MAME `galaxian_a.cpp` 的离散音效电路仿真，原版只有 9 个发声事件。
本项目此前多出三个原版**根本不存在**的音效——敌人开火（`ENEMY_FIRE`）、过关 jingle
（`WAVE_CLEAR`）、`GAME_OVER` 重播死亡音，已一并移除；同时补上原版开局的**开场旋律**
（`GAME_START`，对应 `COMPLEX_SOUNDS` 序列 `$1E68`）。

- 开场旋律的音高**不是**逐音还原：原版由声音 CPU 逐字节吐出频率表，该 ROM 数据本环境
  未取得 dump，`SoundPlayer.gameStartMelody()` 是按听感重写的 A 小调琶音，代码注释已声明。
- 投币音（`COIN_INSERT`）**未实现**：本项目是免费模式，没有任何投币/信用流程，
  加了也没有触发点，只会是死代码。
- `ENEMY_DIVE` / `FLAGSHIP_DIVE` **保留现有音色**，未改成原版的单噪声通道按音高变化——
  这两条音效是用户逐版试听锁定的（见 `SoundPlayer` 中两处「试听台」注释），
  覆写会推翻既有决策；且原版 PITCH 寄存器的实际频率值同样依赖未取得的 ROM 数据。

### 6.4 最高分落盘（需求 §3.8）

- `HighScoreStore`：纯文本一行整数写 `cannon-bee/.highscore`，读写失败一律静默降级为 0。
- 启动时 `world.setHiScore(load())`；`GamePanel` 在进入 `GAME_OVER` 且分数增长时落盘一次
  （`savedHiScore` 去重，避免每帧 IO）。
- HUD 用 `max(hiScore, scoreOf(0), scoreOf(1))` 显示，保证「本局正在刷新最高分」时数字实时上涨。

---

## 7. 测试策略

- **规则内核**：`model.SelfTest` 把 A1–A16 落成断言（133 条），覆盖编队构成、单发、状态机、
  计分四档、逃逸累加、暂停冻结、确定性整轮，以及双人轮流（A26：各自计分/命数共享/换人，
  A27：奖励命按合计分）。
- **渲染**：`ui.UiSelfTest` 离屏渲染 + 读回像素（24 条），验证 HUD 不压编队、配色可区分、
  暂停变暗、最高分往返、静音切换、双人两行分数与暗色高亮——「能出图」不等于「版式对」，
  靠像素断言兜底。
- **探针**：`--probe` 用 `ui.UiProbe` 导出诊断截图；`ui.WindowProbe` 做真机窗口回归；
  `model.BalanceProbe` 是"机器人能否活下来"的平衡性工具。其余开发期遗留探针已清理。
- **变异测试思路**：故意改坏单发限制 / 编队开火 / 800 档 / 递减间隔，对应断言必须失败。

---

## 8. 已知取舍

| 取舍 | 理由 |
| --- | --- |
| 双人 = 轮流而非同屏 | 原版就是轮流；同屏双打要拆两套实体/碰撞，收益不抵复杂度 |
| 双人共用一份命数 | 对齐街机：轮流模式下命数属于"这台机器"而不是某个人 |
| 离队弧照表、弧后追尾用公式 | 离队弧是「先甩后扑」的辨识度来源，逐帧照抄原版 $1E00 表；弧之后的追尾**原版有明确算法**（`$0E2B` 纵向每帧固定 +1px 匀速下坠；`$0DDD-$0E1E` 按玩家横向距离算出横向偏移初值、绝对值夹在 48~112px，`$116B` 每帧按 Speed 累加 1~4 次固定增量，见 `probe-galaxian.asm:4412` 的 `djnz`），本作未照做，仍用「正弦+按距离比例朝玩家收拢」，属**待拍板的已知偏差**，不是「原版无数据」 |
| 无 CRT 扫描线 / 设置面板 / F1 叠层 | v1 未实现，已在需求 §7 与 README 标注 |
| 最高分纯文本 | 出错可手改，不引 JSON/序列化依赖 |
