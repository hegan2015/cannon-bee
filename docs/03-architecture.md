# 大炮打蜜蜂（Galaxian 复刻）· 架构设计

版本：v1.0
上游：`01-requirements.md`
下游：`04-detailed-design.md`

---

## 1. 架构目标

三个硬约束决定了本项目的架构：

| 约束 | 出处 | 架构含义 |
| --- | --- | --- |
| 内核可无头测试 | 需求 §5 可测试性 | `src/model/**` 不得 import `java.awt` / `javax.swing` |
| 固定步长 60Hz | 需求 §5 帧率 | 逻辑与渲染解耦，逻辑只接受 `dt`，不读时钟 |
| 数值改一处全局生效 | 需求 §1 | 所有可调数值集中在 `Tuning` |

第 1 条是最强约束，它直接决定了包结构与依赖方向。

---

## 2. 分层

```
┌─────────────────────────────────────────────────────────┐
│  ui 层（可有 AWT/Swing）                                 │
│    GalaxianGame   窗口入口、装配面板、Esc 退出            │
│    GamePanel      主循环、键位映射、音效调度              │
│    Renderer       实体绘制（蜜蜂/旗舰/炮台/弹）           │
│    Theme          配色                                   │
│    HighScoreStore 最高分落盘（.highscore）                │
│    （SettingsPanel 静音/扫描线面板：v1 未实现，见需求 §7） │
└───────────────────────┬─────────────────────────────────┘
                        │ 只读：World 的查询接口
                        │ 写入：Input 值对象
┌───────────────────────▼─────────────────────────────────┐
│  model 层（零 GUI 依赖，纯 JVM）                          │
│    World          世界状态 + step(dt, input)             │
│    Formation      编队槽位表（46 个固定位置）             │
│    Enemy          蜜蜂实体（含状态机）                    │
│    EnemyType      蓝/紫/红/旗舰 类型与数值               │
│    PlayerShip     玩家炮台                               │
│    Bullet         子弹实体（玩家/敌人通用）               │
│    DiveScheduler  俯冲调度（间隔随剩余数递减）            │
│    Scoring        计分表与累计                           │
│    GameState      状态机（TITLE/PLAYING/…）              │
│    Effect         爆炸粒子                               │
│    Tuning         全部数值常量                           │
│    Rand           确定性随机（种子可注入）                │
└─────────────────────────────────────────────────────────┘
┌─────────────────────────────────────────────────────────┐
│  audio 层（无头环境降级为空实现）                         │
│    SoundSynth     波形合成                               │
└─────────────────────────────────────────────────────────┘
```

### 2.1 依赖规则（可被静态检查）

1. `model` 不得依赖 `ui` 或 `audio`。
2. `ui` 可以依赖 `model`，反之不行。
3. `model` 中不得出现 `java.awt`、`javax.swing`、`java.awt.image` 的 import。

第 3 条用一条 grep 就能验证，会写进自测（见 §7）。

### 2.2 为什么 UI 不直接改 World

UI 把输入翻译成 **`Input` 值对象**（`left/right/fire` 布尔位），
`World.step(dt, input)` 内部决定如何消费。好处：

- 输入对逻辑的影响可被测试（给定 Input 序列，断言世界变化）。
- 不存在「UI 直接写 `enemy.x` 绕过状态机」的后门。

**唯一例外**：`World` 暴露只读查询（`enemies()`、`playerBullet()`、`player()`），
UI 渲染时直接读，避免每帧构造大量快照对象。

---

## 3. 主循环

### 3.1 固定步长 + 累加器

```java
// ui.GalaxyGame 循环骨架（渲染线程，目标 60fps）
long prev = System.nanoTime();
double acc = 0;
final double STEP = 1.0 / 60;

while (running) {
    long now = System.nanoTime();
    double dt = (now - prev) / 1e9;
    prev = now;
    if (dt > 0.25) dt = 0.25;      // 窗口拖动/系统休眠后防爆冲
    acc += dt;
    while (acc >= STEP) {
        world.step(STEP, input.poll());
        acc -= STEP;
    }
    panel.repaint();
    Thread.sleep(1);
}
```

**为什么固定步长**：敌人速度是 px/s。若用可变 dt，帧率波动会让同样的俯冲
走出不同轨迹，玩家会觉得「躲不掉」。固定步长让每逻辑帧的位移恒定，
这是 NES 原版（每帧固定位移）的手感来源。

**暂停**：`acc` 清零且不调用 `step`，因此逻辑时间不前进（需求 A15）。

### 3.2 逻辑帧内的执行顺序

顺序错了会产生隐蔽 bug（比如编队中的蜜蜂误开火、俯冲回归错位），因此定死：

```
step(dt, input):
  1. if (state != PLAYING) { 只更新计时器; return; }
  2. updatePlayer(input)          // 左右移动、开火（受单发限制）
  3. updatePlayerBullet(dt)       // 向上飞行、命中判定、出界释放
  4. updateDiveScheduler(dt)      // 按剩余数决定是否发起新的俯冲
  5. updateEnemies(dt)            // 状态机：FORMATION/DIVING/RETURNING
  6. updateEnemyBullets(dt)       // 向下飞行、命中判定
  7. updateCollisions()           // 玩家 vs 敌机/敌弹
  8. updateWave(dt)               // 清场判定、波次推进、逃逸计时
  9. updateBonusLife()            // 7000 分奖励命
 10. updateEffects(dt)            // 爆炸粒子
```

**第 3 步必须早于第 8 步**：否则最后一只蜜蜂的死讯可能被「清场判定」漏掉，
玩家打完却发现没进下一波。

### 3.3 线程边界

`World.step()` 由循环线程调用，`GamePanel.paintComponent()` 由 EDT 调用，
两者会并发访问 `enemies` 列表。**必须在 `World` 上持锁**：

```java
// 循环线程
synchronized (worldLock) { world.step(STEP, input); }

// EDT
synchronized (worldLock) { renderer.draw(g, world); }
```

这是 tank 项目踩过的坑：307 项测试全绿，一开窗口就抛
`ConcurrentModificationException`。本项在实现阶段直接内建，不等踩。

---

## 4. 核心数据结构

### 4.1 编队槽位（本项目最关键的抽象）

编队不是「46 个自由实体」，而是 **46 个固定槽位 + 占用它的实体**。

```java
final class Slot {
    final int row, col;
    final double x, y;     // 槽位中心（预计算）
    Enemy occupant;        // null 表示已被清空
}
```

**为什么用槽位而不是自由列表**：

1. **俯冲回归**需要知道「回哪儿」。实体自己记 `slotIndex`，回归时直接插值飞回去。
2. **清场判定** = 所有槽位 `occupant == null`，不用遍历实体列表算存活数。
3. **编队显示**天然对齐，不需要每帧算布局。
4. **逃逸加的旗舰**只需往槽位表顶部加行，不扰乱已有布局。

槽位表在 `Formation` 里一次性构建：

| 行 | 类型 | 数量 | 说明 |
| --- | --- | --- | --- |
| 0 | 旗舰 | 2 | 居中，可因逃逸累加至 10 |
| 1 | 红蜂 | 6 | 护卫来源 |
| 2 | 紫蜂 | 8 | |
| 3~5 | 蓝蜂 | 10×3 | |

居中算法：一行 n 个槽位，第 i 个的
`x = CX + (i - (n-1)/2.0) * 该行间距`。`CX = 112`（224/2）。

**各行间距**：蓝/紫/红三行是 1 列 = `COL_GAP(22)`。旗舰行是 **3 列**
（`Tuning.FLAGSHIP_COL_SPAN`），依据原版 `$051B` 打包编队表末行 `40 02`
（= bit6 | bit9，列 6 与列 9）。2 架旗舰因此落在 x=79 / 145，间隔 66px。

**逃逸累加的处理**：旗舰数从 2 变成 3、4…10 时，该行槽位由 2 个变多。
此时**只用一行旗舰行，槽位按新数量重算居中**，其他行不动。
3 列间距只在放得下时使用：10 架 × 3 列 = 27 列 = 594px，远超 224 宽的屏幕，
所以 `Formation.columnGapCols()` 按 `(WORLD_W - FLAG_W) / ((n-1) * COL_GAP)`
求出能放下的最大列数并逐级收紧。不压缩的话编队首位就在屏幕外，横向滚动的
边界判据会永远成立，整团卡死在一边。

**编队横向滚动**（对齐原版 `$093E HANDLE_SWARM_MOVEMENT`）：整团以
**1px / 4 帧**离散步进左右移动，撞到边界反向。边界不是固定值，而是每步按
**当前仍存活的外侧槽位**实时算（`World.swarmScrollRange()`）——对应原版
`$0988 SET_ALIEN_PRESENCE_FLAGS` 按列探测。因此满编时只能小幅晃动 ±7px，
外层列被打空后编队摆得更开。注意不能用 `enemies` 列表算边界：那是波次开始时
的快照、含已死对象，会把边界永远钉在满编宽度上。

### 4.2 敌人状态机

```java
enum EnemyState { FORMATION, DIVING, RETURNING, DEAD }

final class Enemy {
    EnemyType type;
    EnemyState state;
    double x, y;          // 当前坐标
    int slotIndex;        // 归属槽位
    double diveTimer;     // 俯冲已持续时间
    double divePhase;     // 俯冲曲线相位（每只不同，避免整齐划一）
    double fireTimer;     // 下次可开火时间
    int escorts;          // 仅旗舰：当前存活的护卫数
    int escortsAtDive;    // 仅旗舰：起飞时的护卫数（决定 800 分判定）
}
```

转移规则：

| 从 | 到 | 条件 |
| --- | --- | --- |
| FORMATION | DIVING | `DiveScheduler` 选中 |
| DIVING | RETURNING | 飞出屏幕底部或左右边界 |
| RETURNING | FORMATION | 距槽位 < 3px |
| 任意 | DEAD | 被玩家子弹命中 |

**每帧只有 DIVING 状态才允许开火**（需求 C7），这一条写在 `Enemy.canFire()`
里，全项目唯一出处。`canFire()` 只是第一道门：真正的发射判定还要求「在可开火
纵深带内 + 横向对准玩家 + 首发冷却已清」，四条合起来才出一发，详见 04 §4.3。

### 4.3 俯冲轨迹

俯冲分两段：离队先走 $1E00 弧表（48 帧），之后才是朝玩家追尾。

本项目**离队弧取 `$1E00` 表的纵向分量逐帧照表**（`Tuning.ARC_DX`，48 对；本作把它用在横向上，
原版的横向分量与轴向归属见 04 §4.3 的偏差说明），
弧走完之后的追尾仍用参数化曲线：

```
前 48 帧：x += ARC_DX[arcFrame] * ARC_SPEED * dt   // 先向外甩 16px，再收回 -2px
之后    ：x += 正弦摆动 + 朝玩家收拢
y(t)    ：匀速下坠（速度随波次提升）
```

```java
if (arcFrame < ARC_DX.length) {                 // 第一段：离队弧，不追玩家
    x += ARC_DX[arcFrame] * ARC_SPEED * dt;
    arcFrame++;
    x = clamp(x, 0, WorldW);                    // 贴边截断，防止半屏外
} else {                                        // 第二段：追尾
    double amp  = min(SWAY_AMP, |player.x - x| * HOME_PULL * SWAY_HOME_RATIO)
                  * swayScale * type.swayStyle();
    double sway = sin(diveTimer * SWAY_FREQ + phase) * amp * dt;
    double home = (player.x - x) * HOME_PULL * dt;
    x += sway + home;
}
y += DIVE_BASE_SPEED * waveSpeedMul * type.diveSpeedMul() * dt;
```

- 弧段**不追玩家**：原版离队就是先画一段不讲理的弧，这是辨识度的来源。
  若在弧段加收拢项，弧会被拉直，等于没做。
- 追尾段的摆动幅度受**距离约束**：靠近玩家时自动衰减，避免正弦反向半周
  把敌人推离玩家（否则会有「冲过来→退回去→再冲」的犹豫感）。
- `HOME_PULL` 让蜜蜂朝**开火那一刻**的玩家位置收拢，玩家必须移动才能躲。
- `phase` 每只随机，避免所有蜜蜂排出同一轨迹。
- 中段可能**翻跟头**（`World#updateLoop`：半径 16px、0.8s 整圆、朝玩家那侧、每段俯冲最多一次），
  纵向另有 ±15% 的**支点偏置**（玩家在左/右决定下沉更快还是先拉开），两者都只改观感不改量级，
  详见 04 §4.3。

`diveSpeed` 随波次提升，封顶（需求 §3.7）。

### 4.4 玩家单发子弹（需求 C4）

```java
final class PlayerShip {
    Bullet bullet;    // 只能有 0 或 1 个
    double cooldown;
}
```

`tryFire()` 的三个守卫，**顺序不能换**：

```java
if (bullet != null) return;      // 已有子弹在场
if (cooldown > 0) return;        // 冷却中
bullet = new Bullet(...);        // 发射
cooldown = FIRE_COOLDOWN;
```

子弹消失的三个出口都置 `bullet = null`：命中敌机、飞出顶部、玩家死亡时清理。
**漏掉任何一个出口，玩家就永远打不出第二发** —— 这是本作最致命的 bug，
自测专门覆盖（A3）。

### 4.5 旗舰评分（需求 C10）

旗舰分数在**击落瞬间**按护卫存活数结算：

```java
int flagshipScore(Enemy flag) {
    if (flag.state != DIVING) return Tuning.SCORE_FLAG_FORMATION;   // 60
    if (flag.escorts == 2) return Tuning.SCORE_FLAG_2_ESCORTS;      // 300
    if (flag.escorts == 1) return Tuning.SCORE_FLAG_1_ESCORT;       // 200
    // 0 护卫存活
    if (flag.escortsAtDive == 2) return Tuning.SCORE_FLAG_ESCORTS_KILLED; // 800
    return Tuning.SCORE_FLAG_SOLO;                                   // 150
}
```

`escortsAtDive` 是关键：同样是「0 护卫存活」，**起飞时就 0 个**（单独俯冲，150）
和**起飞时 2 个但都被打掉了**（800），分数差 5 倍。只用 `escorts` 无法区分，
必须额外记录起飞时的数量。

红蜂被击落时，遍历当前俯冲中的旗舰并 `escorts--`。

---

## 5. 波次与逃逸

```java
final class WaveManager {
    int wave;
    double elapsed;
    int flagshipsToSpawn;   // 逃逸累加

    void onCleared() {
        wave++;
        elapsed = 0;
        // 检查是否有旗舰逃逸过，决定下一波旗舰数
    }
}
```

**逃逸判定**（需求 C14）：残局（剩余 ≤3）时，若仍有旗舰在 FORMATION 状态，
计时 12s；超时则转 ESCAPING，向上飞出屏幕后 `flagshipsToSpawn++`。
上限 10。

**为什么只允许旗舰逃逸**：蜜蜂逃逸会让清场永远无法完成（死循环）；
旗舰逃逸则是原版设计，玩家要选择「先打光它拿分」还是「让它跑、下轮多只旗舰」。

---

## 6. 计分与奖励命

`Scoring` 集中保管分数表，`World` 只调用不内联数字：

```java
final class Tuning {
    static final int SCORE_BLUE_FORMATION   = 30;
    static final int SCORE_BLUE_DIVING      = 60;
    static final int SCORE_PURPLE_FORMATION = 40;
    static final int SCORE_PURPLE_DIVING    = 80;
    static final int SCORE_RED_FORMATION    = 50;
    static final int SCORE_RED_DIVING       = 100;
    static final int SCORE_FLAG_FORMATION   = 60;
    static final int SCORE_FLAG_SOLO        = 150;
    static final int SCORE_FLAG_1_ESCORT    = 200;
    static final int SCORE_FLAG_2_ESCORTS   = 300;
    static final int SCORE_FLAG_ESCORTS_KILLED = 800;

    static final int BONUS_LIFE_EVERY = 7000;
}
```

奖励命用「下一个阈值」而非「是否跨过」：

```java
if (score >= nextLifeAt) { lives++; nextLifeAt += 7000; }
```

用 `>=` 而不是 `==`：一次击落旗舰拿 800 分可能一次跨过多档，`==` 会漏。

---

## 7. 可测试性设计

### 7.1 无头自测

`./run.sh --test` 跑两段：

| 套件 | 覆盖 |
| --- | --- |
| `model.SelfTest` | 编队构成、状态机、单发子弹、计分表、俯冲调度、波次、逃逸、奖励命 |
| `ui.UiSelfTest` | 渲染像素、HUD 版面、输入栈、固定步长、暂停时序 |

### 7.2 确定性随机

所有随机走 `Rand` 类，种子可注入：

```java
Rand rand = new Rand(42L);   // 测试固定种子
```

自测用固定种子，断言可复现；实际游戏用系统时间种子。

### 7.3 静态依赖检查

自测里断言：

```java
// model 不得依赖 awt/swing
Files.walk(modelDir).forEach(f -> assertNoImport(f, "java.awt", "javax.swing"));
```

### 7.4 变异测试

沿用 tank 的做法：故意改坏实现验证测试能抓到。本项至少覆盖：

| 变异 | 期望 |
| --- | --- |
| 单发限制去掉 | A3 失败 |
| 编队中允许开火 | A5 失败 |
| 旗舰 800 分改回 150 | A8 失败 |
| 俯冲间隔不随剩余数递减 | A10 失败 |
| 暂停时仍 step | A15 失败 |

---

## 8. 目录结构

```
cannon-bee/
├── run.sh                  编译 / 自测 / 启动
├── README.md
├── docs/
│   ├── 01-requirements.md
│   ├── 02-prototype.md
│   ├── 03-architecture.md   本文
│   ├── 04-detailed-design.md
│   └── prototype/index.html 可点击原型
└── src/
    ├── model/              规则内核，零 GUI 依赖
    ├── audio/              程序化音效
    └── ui/                 Swing 渲染 / 输入 / 主循环
```

---

## 9. 已知风险与对策

| 风险 | 对策 |
| --- | --- |
| 俯冲曲线调不出来，无人机感 | 参数全部进 `Tuning`，原型里先调好数值（本次已完成） |
| 单发子弹的回归 bug 导致卡弹 | 三个释放出口都写自测；变异测试验证 |
| 线程竞态（tank 踩过） | 一开始就 `synchronized (worldLock)` |
| 旗舰逃逸导致波次无法结束 | 只允许旗舰逃逸，蜜蜂必定回归 |
| 无头测试通过但真机崩 | 交付前必须真开窗口跑一段（写进验收） |
