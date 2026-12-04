package model;

import java.util.List;

/**
 * 俯冲调度器（需求 C12）。
 *
 * <p>职责很窄：每隔一段时间，从编队里挑一只出来俯冲。但「隔多久」「挑谁」
 * 「同时几只」三个规则决定了整局的节奏，所以单独成类便于测试。
 */
public final class DiveScheduler {

    private double timer = 1.2;
    private final Rand rand;
    /** 翻跟头抽签专用的随机源，与主随机流隔离（见构造器注释）。 */
    private final Rand loopRand;

    /** 内部时钟（秒），只用于统计「最近掉命」滑动窗口（C⑥）。 */
    private double clock = 0;

    /** 玩家近期掉命的时间戳，超出 {@link Tuning#ADAPT_WINDOW_SEC} 就丢弃。 */
    private final java.util.ArrayDeque<Double> recentDeaths = new java.util.ArrayDeque<>();

    /** 玩家当前横坐标，包夹（B④）要靠它判断「另一侧」是哪边。 */
    private double playerX = Tuning.WORLD_W / 2.0;

    /** 当前波次，决定同屏可出击数（#7，原版 $1352-$135E 的难度映射）。 */
    private int wave = 1;

    /**
     * 下一次从哪一侧出兵：true = 右翼，false = 左翼（原版
     * {@code ALIENS_ATTACK_FROM_RIGHT_FLANK @ $4215}，见 {@code $136F}）。
     *
     * <p>原版每次出击后由 {@code $1426} 的同一标志决定 {@code ArcClockwise}，
     * 并在下一轮翻转——玩家看到的是蜂群<b>左右轮流</b>扑下来，而不是随机一点。
     */
    private boolean attackFromRight = false;

    /**
     * 「受惊」剩余时间（#4）：击落俯冲中的旗舰后置位，归零前不放新蜜蜂离队。
     *
     * <p>递减条件照抄原版 {@code $169E}：<b>场上还有俯冲者时不递减</b>，
     * 所以惊吓会一直延续到这一批人全落地。
     */
    private double shockTimer = 0;

    public DiveScheduler(Rand rand) {
        this(rand, new Rand(0x2E1B5A3DL));
    }

    /**
     * @param loopRand 翻跟头抽签<b>专用</b>的随机源。
     *
     * <p>为什么单独一条流：抽签是纯装饰性决策（这只蜜蜂要不要耍个花招），
     * 不该挪动「谁俯冲、何时俯冲、何时开火」的既有随机序列。共用一个
     * {@link Rand} 时，多消耗一次 {@code next()} 就会把整局轨迹推后一位，
     * 前一秒还成立的回归断言下一秒就翻车——改一个观感参数连带全盘走位，
     * 那不是随机性，是噪声。
     */
    public DiveScheduler(Rand rand, Rand loopRand) {
        this.rand = rand;
        this.loopRand = loopRand;
    }

    /** 记录一次玩家掉命，供自适应难度（C⑥）使用。 */
    public void notePlayerDeath() {
        recentDeaths.addLast(clock);
    }

    public void setPlayerX(double x) {
        this.playerX = x;
    }

    /** 当前波次，供 #7 的出击数上限使用。 */
    public void setWave(int wave) {
        this.wave = Math.max(1, wave);
    }

    /** 击落俯冲中的旗舰 → 蜂群受惊（#4，原版 $127F / $1688）。 */
    public void noteFlagshipKilled() {
        shockTimer = Tuning.SHOCK_SECONDS;
    }

    /** 受惊剩余时间（秒），自测用。 */
    public double shockTimer() {
        return shockTimer;
    }

    /** 下一次出兵是否来自右翼，自测用。 */
    public boolean attackFromRight() {
        return attackFromRight;
    }

    /** 当前的自适应间隔倍率（C⑥）：挨打就放宽，稳住就收紧。 */
    public double gapMultiplier() {
        while (!recentDeaths.isEmpty()
                && clock - recentDeaths.peekFirst() > Tuning.ADAPT_WINDOW_SEC) {
            recentDeaths.pollFirst();
        }
        int deaths = recentDeaths.size();
        if (deaths == 0) return Tuning.ADAPT_CLEAN_MUL;
        double mul = 1.0 + deaths * Tuning.ADAPT_GAP_PER_DEATH;
        return Math.max(Tuning.ADAPT_GAP_MIN_MUL,
                Math.min(Tuning.ADAPT_GAP_MAX_MUL, mul));
    }

    public void reset(double delay) {
        this.timer = delay;
        // 新一波 = 新的惊吓周期，否则上一波打掉旗舰留下的计时会压住开场节奏
        this.shockTimer = 0;
        this.attackFromRight = false;
    }

    /** 当前应采用的俯冲间隔：剩余越少越频繁。 */
    public static double gapFor(int aliveCount) {
        if (aliveCount > 30) return Tuning.DIVE_GAP_GT30;
        if (aliveCount > 20) return Tuning.DIVE_GAP_20_30;
        if (aliveCount > 10) return Tuning.DIVE_GAP_10_20;
        if (aliveCount > 3) return Tuning.DIVE_GAP_3_10;
        return Tuning.DIVE_GAP_LE2;
    }

    /** 同屏俯冲上限：残局前 2 只，中期 3 只；高波次再放宽（#7）。 */
    public static int diveCapFor(int aliveCount, int wave) {
        int byWave = Math.min(Tuning.DIVE_CAP_MAX,
                Tuning.DIVE_CAP_BASE + Math.max(0, wave - 1) / Tuning.DIVE_CAP_WAVE_STEPS);
        int byAlive = aliveCount < Tuning.DIVE_CAP_THRESHOLD
                ? Tuning.DIVE_CAP_LATE : Tuning.DIVE_CAP_NORMAL;
        // 取大：难度档（波次）能把上限<b>抬高</b>到残局水平之上——原版
        // $1352-$135E 的槽位数只由难度决定，与剩余数量无关。若取小，高波次
        // 满编会被 byAlive=2 压住，#7 等于没做（实测 w1=2、w10=2）。
        return Math.min(Tuning.DIVE_CAP_MAX, Math.max(byWave, byAlive));
    }

    /**
     * 推进计时，必要时发起俯冲。
     *
     * @param enemies 全部敌人（含已死的，内部自己过滤）
     * @return 本次发起俯冲的敌人列表（含被征召的护卫），UI 可据此播音效
     */
    public List<Enemy> update(double dt, List<Enemy> enemies, int aliveCount) {
        List<Enemy> started = new java.util.ArrayList<>();

        // 残局：全员连续俯冲，不走计时器（需求 C12）。
        // 但旗舰必须留在编队——否则它一归队就立刻再俯冲，逃逸计时（C14）
        // 永远累计不到 12s，旗舰就永远逃不掉。让旗舰留守，才谈得上「逃逸」。
        if (aliveCount <= Tuning.ENDGAME_THRESHOLD) {
            for (Enemy e : enemies) {
                if (e.isAlive() && e.state == EnemyState.FORMATION
                        && !e.type.isFlagship()) {
                    startDive(e, enemies);
                    started.add(e);
                }
            }
            return started;
        }

        clock += dt;

        int diving = 0;
        for (Enemy e : enemies) {
            if (e.isAlive() && e.state == EnemyState.DIVING) diving++;
        }

        // #4 受惊：击落俯冲中的旗舰后，一段时间内不许新蜜蜂离队。
        // 递减条件照抄原版 $169E——场上还有俯冲者时不递减，惊吓延续到这批人落地。
        // 编队只剩 3 只以内时旁路（原版 $1692 的 HAVE_AGGRESSIVE_ALIENS）。
        if (shockTimer > 0) {
            if (aliveCount <= Tuning.SHOCK_BYPASS_ALIVE) {
                shockTimer = 0;
            } else {
                if (diving == 0) shockTimer -= dt;
                if (shockTimer > 0) return started;   // 受惊期间不推进出兵计时
            }
        }

        timer -= dt;
        if (timer > 0) return started;

        // C⑥ 自适应难度：近期掉命多就拉长间隔，表现稳定就收紧。
        timer = gapFor(aliveCount) * gapMultiplier();

        int cap = diveCapFor(aliveCount, wave);
        if (diving >= cap) return started;

        Enemy pick = pickCandidate(enemies);
        if (pick != null) {
            startDive(pick, enemies);
            started.add(pick);

            // B④ 交叉包夹：再从玩家另一侧放一只，形成左右夹击。
            // 要留出同屏名额（cap），否则会把编队一次抽空。
            if (diving + 1 < cap && rand.next() < Tuning.PINCER_CHANCE) {
                Enemy mate = pickOppositeSide(enemies, pick);
                if (mate != null) {
                    startDive(mate, enemies);
                    started.add(mate);
                }
            }
        }
        return started;
    }

    /**
     * 选一只在玩家<b>另一侧</b>的编队蜜蜂，用于交叉包夹（B④）。
     *
     * <p>「另一侧」指相对玩家位置而言：刚起飞那只在玩家左边，就再挑一只
     * 在玩家右边的。这样两只同时压下来，玩家朝着一边躲会撞上另一只。
     *
     * <p>两侧都得有足够的备选（{@link Tuning#PINCER_MIN_SIDE}），否则宁可
     * 不包夹——只剩单侧时硬凑一只会把编队抽歪，看起来像卡顿而不是战术。
     */
    private Enemy pickOppositeSide(List<Enemy> enemies, Enemy first) {
        List<Enemy> left = new java.util.ArrayList<>();
        List<Enemy> right = new java.util.ArrayList<>();
        for (Enemy e : enemies) {
            if (!e.isAlive() || e.state != EnemyState.FORMATION) continue;
            if (e.type.isFlagship()) continue;      // 旗舰另走自己的概率，不参与包夹
            if (e.x < playerX) left.add(e); else right.add(e);
        }
        // first 在玩家哪一侧，就取另一侧；若 first 恰好压在玩家身上，取人多的那侧
        boolean firstLeft = first.x < playerX;
        List<Enemy> want = firstLeft ? right : left;
        List<Enemy> other = firstLeft ? left : right;
        if (want.size() < Tuning.PINCER_MIN_SIDE) {
            if (other.size() < Tuning.PINCER_MIN_SIDE) return null;
            want = other;
        }
        return want.get(rand.nextInt(want.size()));
    }

    /**
     * 按当前出击侧从候选中挑一只（#2，原版 {@code $136F}/{@code $1426}）。
     *
     * <p>原版挑的是编队<b>最左或最右那一列</b>，再从该列往下扫到第一个有人的行。
     * 本作槽位同列共享同一个 x，所以直接取 x 极值的那一簇即可等价，不必真的
     * 逐行扫描。挑完翻转 {@link #attackFromRight}——这样玩家看到的是蜂群
     * <b>左右轮流</b>压下来，而不是随机一点。
     */
    private Enemy pickFlank(List<Enemy> pool) {
        double best = pool.get(0).x;
        for (Enemy e : pool) {
            if (attackFromRight ? e.x > best : e.x < best) best = e.x;
        }
        List<Enemy> edge = new java.util.ArrayList<>();
        for (Enemy e : pool) {
            if (Math.abs(e.x - best) < 0.5) edge.add(e);
        }
        attackFromRight = !attackFromRight;
        return edge.get(rand.nextInt(edge.size()));
    }

    private Enemy pickCandidate(List<Enemy> enemies) {
        List<Enemy> form = new java.util.ArrayList<>();
        boolean flagshipAlive = false;
        for (Enemy e : enemies) {
            if (e.isAlive() && e.state == EnemyState.FORMATION) {
                form.add(e);
                if (e.type.isFlagship()) flagshipAlive = true;
            }
        }
        if (form.isEmpty()) return null;

        // 旗舰以较低概率出战，且只有存在红蜂护卫时才值得（需求 C9）
        if (rand.next() < Tuning.FLAG_DIVE_CHANCE) {
            List<Enemy> flags = new java.util.ArrayList<>();
            for (Enemy e : form) {
                if (e.type.isFlagship()) flags.add(e);
            }
            if (!flags.isEmpty()) {
                return pickFlank(flags);
            }
        }

        List<Enemy> nonFlag = new java.util.ArrayList<>();
        for (Enemy e : form) {
            if (!e.type.isFlagship()) nonFlag.add(e);
        }
        if (nonFlag.isEmpty()) return pickFlank(form);

        // #6 编队里还有旗舰 → 只派蓝/紫；旗舰全没了才轮到红蜂
        // （原版 $138A 读 HAVE_ALIENS_IN_TOP_ROW：有旗舰走蓝紫行扫描，
        //   没有才 $13BD 从红蜂行开始扫）。红蜂在旗舰存活时是护卫，不该单独出击。
        List<Enemy> pool = nonFlag;
        if (flagshipAlive) {
            List<Enemy> bluePurple = new java.util.ArrayList<>();
            for (Enemy e : nonFlag) {
                if (e.type == EnemyType.BLUE || e.type == EnemyType.PURPLE) bluePurple.add(e);
            }
            if (!bluePurple.isEmpty()) pool = bluePurple;
        }
        return pickFlank(pool);
    }

    /**
     * 让一只蜜蜂开始俯冲。旗舰会顺便征召最多 2 只红蜂护卫（需求 C9）。
     */
    public void startDive(Enemy e, List<Enemy> enemies) {
        if (e.state != EnemyState.FORMATION) return;
        e.state = EnemyState.DIVING;
        e.diveTimer = 0;
        e.arcFrame = 0;
        // #3 每段俯冲最多翻一次跟头，起飞时把上一段的回环状态清掉。
        e.loopAngle = 0;
        e.loopDone = false;
        // 翻不翻在这里一次抽定。放在起飞而不是在起翻判定里每帧掷，是因为
        // 每帧掷会把概率累积成必然（见 Tuning#loopChance 的实测记录）。
        // 用独立的 loopRand，不挪动主随机流（见构造器注释）。
        e.loopPlanned = loopRand.next() < Tuning.loopChance(wave);
        // 起飞即清首发冷却（A① 校准）。
        //
        // 计时器只在俯冲中递减，而它的初值（0.9~1.6s）比「起飞到进入可开火
        // 纵深带」的耗时还长。于是「横向对准玩家的那几帧」永远撞上「计时还没
        // 走完」，两个条件在整段俯冲里从不重叠——实测 60 秒只开火 0~2 发，
        // 瞄准门等于把开火彻底关掉了。首发不该被冷却拖住：它只负责<b>同一次
        // 俯冲内的连发间隔</b>（0.9s > 带内 0.53s，所以一次俯冲最多一发）。
        e.fireTimer = 0;

        if (e.type.isFlagship()) {
            List<Enemy> reds = new java.util.ArrayList<>();
            for (Enemy o : enemies) {
                if (o.isAlive() && o.type.isEscortSource() && o.state == EnemyState.FORMATION) {
                    reds.add(o);
                }
            }
            int n = Math.min(Tuning.MAX_ESCORTS, reds.size());
            e.escorts = n;
            // 记下起飞时的护卫数，供 800 分档判定（需求 C10）
            e.escortsAtDive = n;
            for (int i = 0; i < n; i++) {
                Enemy r = reds.get(i);
                r.state = EnemyState.DIVING;
                r.diveTimer = 0;
                r.arcFrame = 0;
                // 护卫与主攻同一套开火规则：首发不看冷却，只由「对准 + 纵深带」决定。
                // 护卫被锁在旗舰的横向偏移上，通常够不着玩家的竖线，所以这条
                // 不会额外造出子弹雨。
                r.fireTimer = 0;
                // 反向引用：这只红蜂被击落时，要靠它给旗舰扣护卫数
                r.escortOwner = e;
                // 锁定相对旗舰的横向偏移，之后全程贴身（原版行为）
                r.escortOffset = r.x - e.x;
                r.escortOffsetY = r.y - e.y;
            }
        }
    }
}
