package model;

/**
 * 全部可调数值的唯一出处。
 *
 * <p>需求 §1「不做 demo」要求「每个数值在代码里只有一个出处」，
 * 所以这里刻意不做分组注释上的花活——改任何一个数，全局立刻生效。
 *
 * <p>标注了「原版」的是 Galaxian 的真实计分数据（需求 C8/C10），
 * 其余是本作取值（需求 §4 已声明差异）。两者不可混为一谈。
 */
public final class Tuning {

    private Tuning() {}

    // ---------- 战场 ----------
    /** 逻辑战场宽（竖屏 7:8）。 */
    public static final int WORLD_W = 224;
    /** 逻辑战场高。 */
    public static final int WORLD_H = 256;
    /** 竖屏宽高比 224:256 = 7:8，窗口按此等比缩放。 */
    public static final double ASPECT = (double) WORLD_W / WORLD_H;

    // ---------- 玩家炮台 ----------
    public static final double PLAYER_W = 16;
    public static final double PLAYER_H = 12;
    /** 炮台垂直位置固定（需求 C3：只能左右）。 */
    public static final double PLAYER_Y = WORLD_H - 28;
    public static final double PLAYER_SPEED = 150;

    /**
     * 玩家碰撞判定盒（小于机身 16x12）。
     *
     * <p>原版允许擦边，但擦边余量没那么大。早期取 8x6（机身的一半），
     * 实测过于宽松：子弹或蜜蜂明明压在机身边缘却判不死，观感与判定不符。
     * 收到 10x8（机身约 62%x67%）后，判定落在"看得见机身被碰到"的范围里，
     * 仍保留 3px 横向擦边余量。
     */
    public static final double PLAYER_HIT_W = 10;
    public static final double PLAYER_HIT_H = 8;
    public static final double FIRE_COOLDOWN = 0.12;
    public static final int START_LIVES = 3;
    /** 复活后无敌时长。 */
    public static final double RESPAWN_INVULN = 2.0;
    /** 死亡到复位的延迟。 */
    public static final double RESPAWN_DELAY = 1.5;

    // ---------- 实体尺寸 ----------
    public static final double BEE_W = 12;
    public static final double BEE_H = 10;
    public static final double FLAG_W = 16;
    public static final double FLAG_H = 12;

    public static final double PLAYER_BULLET_W = 2;
    public static final double PLAYER_BULLET_H = 8;
    public static final double ENEMY_BULLET_W = 2;
    public static final double ENEMY_BULLET_H = 7;
    public static final double PLAYER_BULLET_SPEED = 420;

    // ---------- 编队 ----------
    public static final double COL_GAP = 22;
    public static final double ROW_GAP = 18;
    /** 编队首行中心的 y。 */
    public static final double FORM_TOP = 34;

    public static final int BLUE_ROWS = 3;
    public static final int BLUE_PER_ROW = 10;
    public static final int PURPLE_COUNT = 8;
    public static final int RED_COUNT = 6;
    public static final int BASE_FLAGSHIPS = 2;
    /** 逃逸累加的旗舰上限（需求 C14）。 */
    public static final int MAX_FLAGSHIPS = 10;
    /** 基础编队总数：2 + 6 + 8 + 30 = 46（需求 C2）。 */
    public static final int BASE_TOTAL = BASE_FLAGSHIPS + RED_COUNT + PURPLE_COUNT
            + BLUE_ROWS * BLUE_PER_ROW;

    // ---------- 俯冲 ----------
    public static final double DIVE_BASE_SPEED = 81;
    /** 波次速度倍率上限（需求 §3.7）。 */
    public static final double DIVE_SPEED_CAP = 1.8;
    public static final double DIVE_SPEED_WAVE_STEP = 0.06;

    public static final double SWAY_FREQ = 2.2;
    public static final double SWAY_AMP = 46;
    /**
     * 摆动幅度相对「朝玩家收拢速度」的上限比例。
     *
     * <p><b>为什么需要这个约束</b>：俯冲时水平方向是「正弦摆动 + 朝玩家收拢」
     * 两个力叠加。接近玩家后收拢项变小（距离近），若摆动仍是满幅 ±46px/s，
     * 其反向半周会把敌人<b>推离玩家</b>，画面上就出现「冲过来→退回去→再冲」
     * 的犹豫感（实测可倒退 6px，水平方向反转 3 次）。
     *
     * <p>0.6 的含义：任何时刻摆动速度最多只有收拢速度的 60%，保证水平方向
     * 的净位移始终朝向玩家，摆动只贡献「蛇形」而不造成倒退。
     */
    public static final double SWAY_HOME_RATIO = 0.6;

    /**
     * 每只蜜蜂摆动风格的随机范围（见 {@link Enemy#swayScale}）。
     *
     * <p>0.15 → 几乎笔直扑击；1.4 → 大幅蛇形绕动。随机分布在两者之间，
     * 让同一波俯冲里既有"直冲型"也有"绕圈型"，避免整队动作雷同。
     */
    public static final double SWAY_SCALE_MIN = 0.15;
    public static final double SWAY_SCALE_MAX = 1.4;
    /** 俯冲时朝玩家收拢的强度，决定「躲不躲得掉」。 */
    public static final double HOME_PULL = 0.9;

    /**
     * 离队弧的横向步长表（原版 {@code INFLIGHT_ALIEN_ARC_TABLE} @$1E00）。
     *
     * <p><b>为什么单独一张表</b>：原版蜜蜂脱离编队时不是直挺挺往下冲，而是先
     * 向一侧「甩」出去再收回来，像画一段圆弧。这段轨迹是逐帧查表得来的，
     * 没有公式——{@code probe-galaxian.asm:6941} 起 51 对 (dX, dY)，本表只取前
     * 48 对。
     *
     * <p><b>为什么是 48 而不是 51</b>：原版 {@code $0D39} 把
     * {@code TempCounter2=12}、{@code TempCounter1=4}，每 4 帧减一次计数器，
     * 12×4=48 帧就走完了 {@code $0DA4} 的收尾分支——表里第 49 对起根本读不到。
     * 剩下 7 字节是填充，{@code $1E68} 紧接着就是开场旋律表。
     *
     * <p><b>形状</b>：dX 全是 -1/0/+1，累计到第 24 对时向左偏 16px，到第 48 对
     * 回到 -2px——「先甩出去再收回」，与纵向位移叠加成那条熟悉的弧。
     *
     * <p>原版还有 {@code ArcClockwise} 位翻转 <b>Y</b> 的符号（{@code $0D7E} 的
     * {@code sub} / {@code $0D84} 的 {@code add}），X 两个分支完全相同。本作纵向
     * 由 {@link #DIVE_BASE_SPEED} 统一驱动，所以只取 dX，见 {@link World}。
     */
    public static final int[] ARC_DX = {
            -1, -1, -1, -1, -1, -1, -1, -1,
            -1, -1, 0, -1, -1, 0, -1, 0,
            -1, 0, -1, 0, 0, -1, 0, 0,
            0, 0, 0, 0, 1, 0, 0, 1,
            0, 1, 0, 1, 0, 1, 1, 0,
            1, 1, 1, 1, 1, 1, 1, 1
    };

    /** 原版以 60Hz 每帧推进一对，故一对 = 1/60 秒。 */
    public static final double ARC_FRAME_SEC = 1.0 / 60.0;
    /** 弧的总时长（48 帧 ≈ 0.8 秒），弧形走完后才交给追尾逻辑。 */
    public static final double ARC_DURATION_SEC = ARC_DX.length * ARC_FRAME_SEC;
    /** 原版每帧最多 1px，换算成速度即 60px/s。 */
    public static final double ARC_SPEED = 60.0;

    // ---------- 翻跟头 loop the loop（#3，原版 $0F79/$101F）----------

    /**
     * 翻跟头的圆半径（px）。
     *
     * <p>原版回环由 ARC 表的 Y 分量正负翻转拼出来，直径约 2 行外星人高度。
     * 本作用一个固定半径的圆近似，16px ≈ 1.6 个蜜蜂高，视觉上够明显又不出屏。
     */
    public static final double LOOP_RADIUS = 16;

    /** 一次 360° 回环的时长（秒）。原版约 48 帧 ≈ 0.8 秒。 */
    public static final double LOOP_DURATION = 0.8;

    /**
     * 每次俯冲「翻不翻跟头」的概率：随波次递增，封顶。
     *
     * <p><b>为什么必须是「每段俯冲抽一次签」而不是每帧掷骰子</b>：起翻判定嵌在
     * 每帧都跑的 DIVING 分支里，原先写 {@code rand.next() < LOOP_CHANCE}。蜜蜂在
     * 带内要待十几帧，于是「30%」被累积成了「必然翻」——实测 150 段俯冲里
     * <b>150 次起翻（100%）</b>，第 5 波 149/150。概率常量完全失效，玩家看到的
     * 就是「每只俯冲的蜜蜂都在转圈」。改成起飞时抽一次签后，比例才真正等于概率。
     *
     * <p><b>为什么随波次递增</b>：翻跟头是空战里最花哨的动作，也该是难度的一部分
     * ——前期偶见、后期频繁，玩家会读成「越来越凶」。线性递增到上限，即便最难
     * 也保留一部分蜜蜂直扑，不至于整队集体转圈（那样反而像 bug）。
     *
     * <p>波次映射：第 1 波 30%，每多一波 +8%，第 7 波起封顶 75%。
     */
    public static double loopChance(int wave) {
        int w = Math.max(1, wave);
        return Math.min(LOOP_CHANCE_MAX, LOOP_CHANCE_BASE + LOOP_CHANCE_STEP * (w - 1));
    }

    /** 第 1 波的翻跟头概率。 */
    public static final double LOOP_CHANCE_BASE = 0.30;
    /** 每多一波，起翻概率增加的幅度。 */
    public static final double LOOP_CHANCE_STEP = 0.08;
    /** 翻跟头概率上限：再高就接近「每只都翻」，失去随机感。 */
    public static final double LOOP_CHANCE_MAX = 0.75;

    /**
     * 允许起翻的纵深窗口：紧贴玩家头顶正上方。
     *
     * <p><b>为什么要贴这么近</b>：回环是「扑到脸上再耍一下」的近身动作。
     * 早先这条带挂在屏幕中部（{@code [96, WORLD_H-96]}），实测起翻点平均
     * 在玩家上方 106px，整个圈飘在半屏高处；上一版收到 51px 仍偏上，且因为
     * 判定是每帧掷骰子（见 {@link #loopChance}），几乎都在进带第一帧就翻，
     * 实际挤在带的上沿（实测占带高 15%），离玩家反而更远。
     *
     * <p>现在带整体压到 {@code [PLAYER_Y-32, PLAYER_Y-16]}。因为抽签只抽一次、
     * 抽中就立刻翻，起翻点落在带的上沿附近：实测平均在玩家上方约 31px
     * （{@code y} 是中心，蜜蜂高 10px、玩家高 12px，故蜜蜂底边离机顶约 20px），
     * 视觉上就是贴着机头翻过去。
     *
     * <p><b>上界为什么是 {@code PLAYER_Y-16}</b>：本作的圈只往上拱
     * （{@code ny = cy - (1-cos a)·R}，最低点就是圆心本身），所以圆心放低不会
     * 在回环中途撞进玩家；取 16 是即便圆心压到带的最低位（212），蜜蜂底边
     * （中心下方 5px = 217）与玩家机顶（中心上方 6px = 222）之间仍留 5px 的缝，
     * 不至于遮住玩家本体。
     */
    public static final double LOOP_MIN_Y = PLAYER_Y - 32;
    /** 允许起翻的最低纵深，见 {@link #LOOP_MIN_Y}：圆心最多降到玩家上方 16px。 */
    public static final double LOOP_MAX_Y = PLAYER_Y - 16;

    // ---------- 纵向支点偏置（#5，原版 PivotYValueAdd $0DF6/$116B）----------

    /**
     * 俯冲纵向下沉速率的侧向偏置幅度（±15%）。
     *
     * <p>原版每只蜜蜂有个 {@code PivotYValueAdd}，起飞时按「玩家在左还是在右」
     * 取值，飞行中再由 {@code $116B} 不断修正：玩家在蜜蜂左边时这个值会被
     * 往一个方向推，直接改变 Y = PivotYValue + PivotYValueAdd 的结果。
     * 表现出来就是「从玩家那一侧扑下来的蜜蜂下沉得更急/更缓」。
     *
     * <p>本作没有 pivot 这一层，用「下沉速率乘一个按玩家所处侧取值的小系数」
     * 近似它的可观察效果。幅度做小并双向对称，只制造轨迹差异，不改变总体难度。
     */
    public static final double PIVOT_Y_BIAS = 0.15;

    public static final double RETURN_SPEED = 90;
    /** 回到槽位的判定阈值（px）。 */
    public static final double RETURN_EPS = 3.0;
    /** 俯冲飞出屏幕后从顶部回归的延迟。 */
    public static final double RETURN_DELAY = 2.0;

    /**
     * 敌弹基础速度。
     *
     * <p>原版描述（StrategyWiki）："The bullets are only <b>nominally faster</b>
     * than they are"——敌弹只比俯冲中的蜜蜂本身快一点点，玩家因此可以用
     * 「比蜜蜂快半步」来预判躲避。之前取 150（≈俯冲速度的 1.9 倍），
     * 变成了「子弹明显比蜜蜂快」，躲避手感和原版不同。
     *
     * <p>78 × 1.3 ≈ 101，回到原版「略快」的相对关系。
     */
    public static final double ENEMY_BULLET_BASE_SPEED = 101;
    public static final double ENEMY_BULLET_PER_WAVE = 4;
    public static final double ENEMY_FIRE_MIN = 0.9;
    public static final double ENEMY_FIRE_RAND = 0.7;
    /** 俯冲中蜜蜂离底部多近停止开火（太近了开火没意义）。 */
    public static final double ENEMY_FIRE_Y_LIMIT = WORLD_H - 70;
    /**
     * 允许开火的纵深下界：蜜蜂要比这条线更深（更靠近玩家）才会开枪。
     *
     * <p>原版 {@code $0E54-$0E63} 拿蜜蜂的<b>纵深刻度</b>逐次 +$19(25px) 去比
     * {@code SHOOT_EXACT_X}($9D=157)，落在序列上才发射——即「下降到玩家附近的
     * 深度带才允许开火」。这条线与 {@link #ENEMY_FIRE_Y_LIMIT} 共同夹出那个带。
     */
    public static final double ENEMY_FIRE_Y_NEAR = PLAYER_Y - 96;

    // ---------- 蜂群智力（对齐原版 AI） ----------

    /**
     * 开火前的横向对准容差（逻辑像素）。
     *
     * <p><b>为什么需要对准</b>：原版 {@code $0E54-$0E63} 在开火前会把蜜蜂的横坐标
     * 与 {@code INFLIGHT_ALIEN_SHOOT_EXACT_X} 逐次比对（每次 +25px），只有落在
     * 序列上才真正发射。也就是说<b>原版的蜜蜂是「对齐了才开枪」</b>，子弹会朝玩家
     * 所在的那条竖线飞过来。此前本作是纯随机计时器——实测开火瞬间平均偏离玩家
     * 44px、命中率 0%，子弹形同装饰。
     *
     * <p>容差不是固定的：原版的 {@code SHOOT_RANGE_MUL}（{@code $4213} 的低字节）
     * 随<b>存活编队行数减少</b>而增大（{@code $15F4} 起），即死得越多、可开火
     * 距离越宽。这里把它折成一个随击杀数增长的容差，见 {@link #enemyAimTolerance}。
     *
     * <p><b>为什么是 16 而不是「玩家命中宽」</b>：{@link #PLAYER_HIT_W} 只有 10px
     * （半宽 5）+ 弹宽半宽 1 = 6px，所以取 6 时<b>每一发都会命中</b>——听起来
     * 很美，实测却是 60 秒只开火 0~2 发。原因是俯冲的横向收敛比想象慢：进可开火
     * 纵深带那一刻平均还离玩家 41~46px，整段俯冲（约 33 帧）里只有 3%~15% 的
     * 俯冲能有一帧进到 6px 内（探针 probe/AimProbe 实测）。容差 6 于是把开火
     * 彻底关掉了，A① 等于没做。
     *
     * <p>16px ≈ 一个半玩家身位：实测 30%~37% 的俯冲能开火（约 6~8 发/分钟），
     * 其中偏得多的那几发会从玩家身边擦过——这不是 bug，是俯冲压制：让玩家
     * 看到子弹、必须侧移，而不是「没有子弹所以随便站」。必中率下降换来的是
     * 敌弹重新有存在感，符合原版「弹幕压制 + 走位」的手感。
     */
    public static final double AIM_TOLERANCE_BASE = 16;

    /**
     * 对准容差随「编队已被打掉的比例」增长的额外幅度（逻辑像素）。
     *
     * <p>对应原版 {@code $15F4} 的 {@code SHOOT_RANGE_MUL} 递增：残局时蜜蜂能从
     * 更远的横坐标就开始朝玩家那条竖线开火，压迫感随战况推进而上升。
     */
    public static final double AIM_TOLERANCE_MAX_BONUS = 14;

    /**
     * 计算当前的对准容差：基础值 + 按击杀比例线性增长的部分。
     *
     * @param aliveRatio 编队仍存活的比例（1.0 = 满编，0.0 = 全灭）
     */
    public static double enemyAimTolerance(double aliveRatio) {
        double cleared = 1.0 - Math.max(0, Math.min(1, aliveRatio));
        return AIM_TOLERANCE_BASE + AIM_TOLERANCE_MAX_BONUS * cleared;
    }

    /**
     * 开火提前量：按玩家当前横向速度朝其行进方向提前瞄准的秒数。
     *
     * <p><b>这不是原版行为</b>——原版只对准「玩家此刻所在的竖线」。但纯对准有
     * 一个副作用：玩家只要一直左右移动，子弹永远打空，AI 显得很蠢。
     * 加一点提前量，让「不停来回晃」不再是无敌策略。
     *
     * <p>取值克制（0.12s）：仅抵消玩家一部分位移，不会变成「预知未来」。
     */
    public static final double AIM_LEAD_SEC = 0.12;
    /** 提前量最多偏出玩家多远（逻辑像素），防止贴边时瞄准点飞出屏幕外过多。 */
    public static final double AIM_LEAD_MAX = 10;

    /**
     * 低空加速扑击的触发高度：蜜蜂纵向越过这条线后开始加速。
     *
     * <p>原版 {@code $0E6B-$0E74}：接近玩家所在水平面时，纵向步进从 1px 提到
     * 1~2px/帧（{@code TIMING_VARIABLE & 1} 决定），即最后一刻突然加速扑脸。
     * 本作匀速滑过，玩家侧移一下就能躲开，缺少这种「最后扑上来」的紧张感。
     */
    public static final double DIVE_RUSH_Y = PLAYER_Y - 72;

    /** 低空加速倍数（原版 1px/帧 → 1~2px/帧，平均约 1.5 倍）。 */
    public static final double DIVE_RUSH_MUL = 1.6;

    /**
     * 同一只蜜蜂「活过几次俯冲」后开始变得粘人。
     *
     * <p>原版 {@code $0FBE-$101C}：{@code SortieCount >= 4} 后，每帧把
     * {@code PivotYValue} 朝玩家挪 1px——<b>同一架飞得越久，越贴脸</b>。
     * 本作的蜜蜂每次俯冲都从零开始算追尾强度，无法积累处「老油条」。
     */
    public static final int VETERAN_SORTIES = 4;

    /**
     * 老手蜜蜂每多活过一次俯冲，追尾拉力额外增加的系数。
     *
     * <p>对应原版 {@code $1013} 的 {@code inc (ix+$09)}：每帧把 pivot 往玩家挪
     * 1px。这里折成拉力倍率，超过 {@link #VETERAN_SORTIES} 次后线性增长。
     */
    public static final double VETERAN_PULL_PER_SORTIE = 0.12;

    /** 老手追尾拉力的倍率上限，避免无限增长后变成「必中」。 */
    public static final double VETERAN_PULL_MAX = 1.8;

    /** 击落俯冲旗舰后其他俯冲者停火时长（需求 C11）。 */
    public static final double FLAGSHIP_SILENCE = 2.0;

    // ---------- 俯冲调度（需求 C12） ----------
    public static final double DIVE_GAP_GT30 = 1.8;
    public static final double DIVE_GAP_20_30 = 1.3;
    public static final double DIVE_GAP_10_20 = 0.9;
    public static final double DIVE_GAP_3_10 = 0.6;
    public static final double DIVE_GAP_LE2 = 0.25;

    public static final int DIVE_CAP_NORMAL = 2;
    public static final int DIVE_CAP_LATE = 3;
    public static final int DIVE_CAP_THRESHOLD = 20;
    public static final int ENDGAME_THRESHOLD = 2;

    /**
     * 同屏可出击数按<b>波次</b>提升的起点与步长（原版 {@code $1352-$135E}）。
     *
     * <p>原版读 {@code DIFFICULTY_BASE_VALUE + DIFFICULTY_EXTRA_VALUE} 除以 2，
     * clamp 到 3 再 +1，得到「可扫描的 INFLIGHT 槽位数」1~4——也就是同一时刻
     * 最多能有几只同时扑下来。本作是免费单档，没有 DIP 难度开关，所以把难度
     * <b>映射到波次</b>：第 1 波 2 只，每 3 波 +1，封顶 4。
     *
     * <p>最终仍与「按存活数算的上限」取小（见 {@code diveCapFor}），所以这只会在
     * <b>高波次</b>放宽，不会让第 1 波结束后突然变凶。
     */
    public static final int DIVE_CAP_BASE = 2;
    public static final int DIVE_CAP_MAX = 4;
    public static final int DIVE_CAP_WAVE_STEPS = 3;

    /**
     * 击落<b>俯冲中的</b>旗舰后，蜂群「受惊」不敢离队的时长（秒）。
     *
     * <p>原版 {@code $127F} 把 {@code ALIENS_IN_SHOCK_COUNTER} 置为 {@code $F0}
     * （240），{@code HANDLE_SHOCKED_SWARM @ $1688} 每帧递减，归零前
     * {@code CAN_ALIEN_ATTACK}/{@code CAN_FLAGSHIP_OR_RED_ALIENS_ATTACK} 都不会置位，
     * 也就是<b>整段时间没有新蜜蜂敢脱队</b>。而且递减有个前提：{@code $169E}
     * 在没有俯冲者时才递减——场上还有人在扑，惊吓就一直不消退。
     *
     * <p>这与本作已有的 {@link #FLAGSHIP_SILENCE} 语义不同：那个只让<b>已俯冲者
     * 停火</b>，编队照常起飞。两条都要有，才等于原版「打掉旗舰能换来一段喘息」。
     */
    public static final double SHOCK_SECONDS = 240.0 / 60.0;

    /**
     * 存活蜜蜂数不超过这个值时，无视「受惊」——对应原版 {@code $1692} 的
     * {@code HAVE_AGGRESSIVE_ALIENS} 旁路：编队只剩 3 只以内就进入狂暴，
     * 惊吓标志直接失效，继续扑人。
     */
    public static final int SHOCK_BYPASS_ALIVE = 3;

    /**
     * 旗舰被选中俯冲的概率（其余给普通蜂）。
     *
     * <p>原版约 1/5（0.2），此处对齐原版取值。
     *
     * <p>曾经提到 0.35，理由是「一层只有 2 只旗舰，按原版概率玩家整局听不到几次
     * 旗舰俯冲音」。但那是在追求手感的前提下做的取舍；既然目标是<b>尽量贴近原版</b>，
     * 就应当回到 0.2。代价是旗舰俯冲（连带护卫小队、专属音效）出现得更少。
     */
    public static final double FLAG_DIVE_CHANCE = 0.2;
    /** 旗舰最多带几个红蜂护卫（需求 C9）。 */
    public static final int MAX_ESCORTS = 2;

    // ---------- 蜂群智力（B④ 交叉包夹 / C⑥ 自适应难度） ----------

    /**
     * 交叉包夹的触发概率（B④）。
     *
     * <p>一次俯冲调度如果判定成功，会<b>同时</b>再从玩家另一侧放一只出来，
     * 形成「一左一右夹住走位」的局面——玩家往哪边躲都会撞上另一只。
     *
     * <p>这是<b>原版没有的增强</b>。原版同一时刻只放一只，靠长期节奏积累压力；
     * 这里补的是「两只协同」这个明显更有压迫感的战术。
     *
     * <p>取 0.35 而不是更高：夹击一旦过密，玩家会被逼到无路可走，
     * 那不是「聪明」而是「不讲理」。
     */
    public static final double PINCER_CHANCE = 0.35;

    /** 交叉包夹要求玩家左右两侧各至少还剩几只可调动的编队蜜蜂。 */
    public static final int PINCER_MIN_SIDE = 2;

    /**
     * 自适应难度的调节力度（C⑥）：玩家每掉一条命，俯冲间隔放宽多少比例。
     *
     * <p>设计动机：瞄准开火（A①）让子弹真正有威胁后，固定难度会同时得罪两类玩家——
     * 新手连第一波都过不去，高手觉得一成不变。这里让调度器读「玩家最近掉命频率」，
     * 挨打就松一点、稳住就紧一点。
     *
     * <p>放宽是<b>乘性</b>的：{@code gap *= 1 + deaths * 本常量}，因此不会因为
     * 掉命次数多而把间隔拉到无限大（上限见 {@link #ADAPT_GAP_MAX_MUL}）。
     */
    public static final double ADAPT_GAP_PER_DEATH = 0.18;

    /** 自适应放宽的上限倍率：再怎么挨打，间隔最多拉到基准的这么多倍。 */
    public static final double ADAPT_GAP_MAX_MUL = 2.0;

    /** 自适应收紧的下限倍率：玩家强势时最多把间隔压到基准的这么多倍。 */
    public static final double ADAPT_GAP_MIN_MUL = 0.65;

    /**
     * 统计「最近掉了多少命」的时间窗口（秒）。
     *
     * <p>用滑动窗口而不是全程累计：全程累计只会让「曾经死过很多次」永久降低难度，
     * 玩家练熟之后强度也回不来。窗口内的近期表现才反映当前水平。
     */
    public static final double ADAPT_WINDOW_SEC = 45.0;

    /** 窗口内没掉命（表现稳定）时，额外收紧的间隔倍率。 */
    public static final double ADAPT_CLEAN_MUL = 0.85;

    // ---------- 逃逸（需求 C14） ----------
    public static final int ESCAPE_REMAIN_THRESHOLD = 3;
    public static final double ESCAPE_TIMEOUT = 12.0;
    public static final double ESCAPE_SPEED = 120;

    // ---------- 计分（原版数据，需求 C8/C10） ----------
    public static final int SCORE_BLUE_FORMATION = 30;
    public static final int SCORE_BLUE_DIVING = 60;
    public static final int SCORE_PURPLE_FORMATION = 40;
    public static final int SCORE_PURPLE_DIVING = 80;
    public static final int SCORE_RED_FORMATION = 50;
    public static final int SCORE_RED_DIVING = 100;
    public static final int SCORE_FLAG_FORMATION = 60;
    public static final int SCORE_FLAG_SOLO = 150;
    public static final int SCORE_FLAG_1_ESCORT = 200;
    public static final int SCORE_FLAG_2_ESCORTS = 300;
    /** 2 护卫全被打掉后再击落旗舰（需求 C10 的最高档）。 */
    public static final int SCORE_FLAG_ESCORTS_KILLED = 800;

    // ---------- 奖励命（需求 C16） ----------
    public static final int BONUS_LIFE_EVERY = 7000;

    // ---------- 编队横向滚动（原版 $093E–$096F HANDLE_SWARM_MOVEMENT） ----------
    /**
     * 编队横向滚动一步的位移（逻辑像素）。
     *
     * <p>原版 $0959 / $096B 每次只对 16 位滚动值做一次 {@code inc hl} /
     * {@code dec hl}，即 1 步 = 1px。所以编队是"一格一格挪"，不是连续平移。
     */
    public static final double SWARM_SCROLL_STEP = 1.0;

    /**
     * 几步一推进：原版 $0953–$0958 用 {@code ld a,($425F)} + {@code and $03}
     * + {@code ret nz} 做门控，只有帧计数低两位为 0 时才走一步。
     *
     * <p>即 <b>4 帧动 1px</b>（60Hz 下约 15px/s）。这个慢速是有 gameplay 意义的：
     * 编队整体漂移只提供"活的"观感，不能快到影响玩家瞄准。
     */
    public static final int SWARM_SCROLL_FRAME_GATE = 4;

    /**
     * 旗舰行相邻两架的列间距（列 = {@link #COL_GAP} 的倍数）。
     *
     * <p>取自原版 $051B 打包编队表末行 {@code 40 02} = 0x0240 = bit6、bit9：
     * 两架旗舰落在列 6 与列 9，<b>相隔 3 列</b>。其余各行的列位
     * （蓝 3–12、紫 4–11、红 5–10）与本项目现有实现一致，无需改动。
     */
    public static final int FLAGSHIP_COL_SPAN = 3;

    // ---------- 背景低音节拍 ----------
    /**
     * 第 1 波的背景低音间隔（秒）。
     *
     * <p>原版 Galaxian 有一记不断重复的低音"呼吸"，波次越高越急。它不是 BGM，
     * 没有旋律，纯粹是紧张感的节拍器：玩家停下来瞄准时，这声音提醒"时间在走"。
     */
    public static final double BASS_INTERVAL_WAVE1 = 0.95;
    /** 每推进一波，间隔缩短多少秒。 */
    public static final double BASS_INTERVAL_PER_WAVE = 0.05;
    /** 间隔下限：再急就变成噪音了。 */
    public static final double BASS_INTERVAL_MIN = 0.45;

    /** 按波次算背景低音间隔。 */
    public static double bassInterval(int wave) {
        double v = BASS_INTERVAL_WAVE1 - BASS_INTERVAL_PER_WAVE * (wave - 1);
        return Math.max(BASS_INTERVAL_MIN, v);
    }

    // ---------- 入场飞入 ----------
    /**
     * 每波开始时编队从屏幕上方"汇入"槽位所用的时间（秒）。
     *
     * <p><b>为什么保留 FORMATION 状态、只叠加偏移</b>：如果新增一个 ENTERING 状态，
     * 那么开局后有一段敌人"还不算在编队里"，所有依赖"开局即在编队"的规则
     * （俯冲调度、清场判定、回归）都要重新定义，改动面远超视觉收益。
     * 用「状态不变 + 位置偏移」实现，规则一行不用改，测试也不会集体失效。
     *
     * <p>取 0.7 秒而不是更长：{@code UiSelfTest} 在开局 1.0 秒时截图并断言
     * 「HUD 区不出现敌机色」。入场若超过 1 秒，飞入中的敌人会正好经过 HUD 带，
     * 让这条版式断言失效。0.7 秒留了 0.3 秒余量。
     */
    public static final double ENTRANCE_TIME = 0.7;
    /** 入场时编队起始位置在槽位上方多远（逻辑像素）。大于战场高度即"从屏幕外飞入"。 */
    public static final double ENTRANCE_DIST = 90;

    // ---------- 其他 ----------
    /** 波次过场提示时长。 */
    public static final double WAVE_BANNER = 1.5;
    /** 爆炸粒子寿命。 */
    public static final double EFFECT_LIFE = 0.5;
    public static final int EFFECT_PARTICLES = 10;

    // ---------- 玩家被炸毁（视觉必须明显重于敌人爆炸） ----------
    /** 玩家爆炸的外圈碎片数。 */
    public static final int PLAYER_BURST_PARTICLES = 22;
    /** 玩家爆炸的粒子寿命：敌人 0.5s，玩家 0.95s，接近两倍。 */
    public static final double PLAYER_BURST_LIFE = 0.95;

    /** 波次速度倍率：1 + 0.06*(wave-1)，封顶 1.8。 */
    public static double waveSpeedMul(int wave) {
        double m = 1 + DIVE_SPEED_WAVE_STEP * (wave - 1);
        return Math.min(m, DIVE_SPEED_CAP);
    }
}
