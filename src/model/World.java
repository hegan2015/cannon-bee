package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 世界内核：所有规则的汇聚点。
 *
 * <p>零 GUI 依赖，全部逻辑可在无头环境断言（需求 §5）。
 * 渲染层通过只读查询（{@link #enemies()} 等）取数据，绝不反向写入。
 */
public final class World {

    private final Rand rand;
    private final DiveScheduler scheduler;

    private GameState state = GameState.TITLE;
    private PlayerShip player;
    private Formation formation;
    private final List<Enemy> enemies = new ArrayList<>();
    private final List<Bullet> enemyBullets = new ArrayList<>();
    private final List<Effect> effects = new ArrayList<>();
    private final List<GameEvent> events = new ArrayList<>();

    /**
     * 双人轮流模式的两份分数：scores[0] 是 1P，scores[1] 是 2P。
     *
     * <p>用数组而不是两个字段，是因为除了「谁在场上」之外别无差异——
     * 命数是共享的（需求 01-requirements §4：双人需拆分键位与共享命数），
     * 轮换时只切换 {@link #activePlayer}，分数自然跟着各自的槽位走，
     * 不需要写「保存/恢复」这种容易漏一处就对不上的搬运动作。
     *
     * <p>单人模式下只用 scores[0]，{@link #score()} 的行为与改造前完全一致。
     */
    private final int[] scores = new int[2];
    /** 当前轮到的玩家下标：0 = 1P，1 = 2P。单人模式恒为 0。 */
    private int activePlayer;
    /** 是否双人轮流模式。 */
    private boolean twoPlayer;
    private int hiScore;
    private int wave = 1;
    private int lives = Tuning.START_LIVES;
    private int nextLifeAt = Tuning.BONUS_LIFE_EVERY;
    /** 逃逸累加：下一波的旗舰数（需求 C14）。 */
    private int flagshipsNextWave = Tuning.BASE_FLAGSHIPS;

    private double globalTime;
    private double invuln;
    private double respawnTimer;
    private double flagshipSilence;
    private double waveBanner;
    private double escapeTimer;
    /** 距离下一次背景低音节拍还有多久。 */
    private double bassTimer = Tuning.BASS_INTERVAL_WAVE1;
    /** 编队入场飞入的剩余时间：>0 时编队在槽位上方，随时间降到 0。 */
    private double entranceTimer;

    /** 编队整体横向滚动偏移（逻辑像素），即原版 SWARM_SCROLL_VALUE 的效果。 */
    private double swarmScroll;
    /** 滚动方向：+1 向右，-1 向左。到边界时翻转。 */
    private int swarmDir = 1;
    /**
     * 距下一次滚动位移已积累的时间（秒）。
     *
     * <p>原版是数帧（{@code $425F & $03}），这里换成时间累积：逻辑步长可能不是
     * 严格的 1/60，数帧会让速率随 dt 漂移；累积到 {@code 4/60} 秒才挪 1px，
     * 60Hz 下与原版逐帧等价，其他 dt 下速率也一致。
     */
    private double swarmScrollAccum;

    /**
     * 玩家上一帧的横向速度（逻辑像素/秒），由 {@link #updatePlayer} 每帧刷新。
     *
     * <p><b>为什么内核要记它</b>：开火提前量（{@link Tuning#AIM_LEAD_SEC}）需要知道
     * 玩家正往哪边跑、跑多快。放在内核是因为「子弹往哪飞」属于游戏规则，
     * 不能让 UI 猜；而且提前量本身是蜂群智力的一部分，要能被自测断言。
     */
    private double playerVx;

    public World() {
        this(System.currentTimeMillis());
    }

    public World(long seed) {
        this.rand = new Rand(seed);
        // 翻跟头抽签走独立随机流（见 DiveScheduler 双参构造的说明）：
        // 抽签是装饰性决策，混进主序列会把「谁俯冲、何时俯冲」的既有轨迹
        // 整体平移，让回归测试变成掷硬币。
        this.scheduler = new DiveScheduler(rand, new Rand(seed * 31L + 17L));
        this.player = new PlayerShip();
    }

    // ================= 只读查询 =================

    public GameState state() { return state; }
    public PlayerShip player() { return player; }
    public List<Enemy> enemies() { return enemies; }
    /** 编队当前横向滚动偏移（自测用，只读）。 */
    public double swarmScroll() { return swarmScroll; }
    public List<Bullet> enemyBullets() { return enemyBullets; }
    public List<Effect> effects() { return effects; }
    public int score() { return scores[activePlayer]; }

    /** 指定玩家的分数（下标 0/1）。HUD 双人模式要同时显示两人分数。 */
    public int scoreOf(int player) { return scores[player == 1 ? 1 : 0]; }

    /** 当前轮到的玩家：0 = 1P，1 = 2P。单人模式恒为 0。 */
    public int activePlayer() { return activePlayer; }

    public boolean twoPlayer() { return twoPlayer; }
    public int hiScore() { return hiScore; }
    public void setHiScore(int v) { hiScore = Math.max(hiScore, v); }
    public int wave() { return wave; }
    public int lives() { return lives; }
    public double globalTime() { return globalTime; }
    public double invuln() { return invuln; }
    public double respawnTimer() { return respawnTimer; }
    public double waveBanner() { return waveBanner; }
    public int aliveCount() { return formation == null ? 0 : formation.aliveCount(); }
    public Formation formation() { return formation; }
    public boolean isInvulnerable() { return invuln > 0; }
    public double flagshipSilence() { return flagshipSilence; }

    /** 「受惊」剩余时间（秒）：击落俯冲旗舰后蜂群不敢离队的计时，自测与调试用。 */
    public double diveSchedulerShockTimer() { return scheduler.shockTimer(); }
    public int flagshipsNextWave() { return flagshipsNextWave; }

    /**
     * 编队当前的整体横向摆动偏移（逻辑像素）。
     *
     * <p>所有处于 FORMATION 的敌人都在 {@code 槽位x + 本偏移} 处。
     * 暴露出来是为了让自测能精确核对「回到槽位」而不是给一个放宽容差——
     * 容差一放宽，就掩盖了真正的归位 bug。
     */
    public double formationSway() {
        return swarmScroll;
    }

    /**
     * 入场时编队相对槽位的纵向偏移（逻辑像素），<b>负数表示在槽位上方</b>。
     *
     * <p>用 ease-out（1-(1-p)²）而不是线性：线性会让编队在最后一帧"啪"地停住，
     * 缓出才有「飞过来、刹住」的重量感。
     *
     * <p>归零后必须严格返回 0（而不是一个极小的残留值），否则原本
     * "敌人正好在槽位上"的所有断言都会带上肉眼看不见但数值上存在的偏移。
     */
    public double entranceOffset() {
        if (entranceTimer <= 0) return 0;
        double p = 1 - entranceTimer / Tuning.ENTRANCE_TIME;  // 0 → 1
        p = Math.max(0, Math.min(1, p));
        double easeOut = 1 - (1 - p) * (1 - p);
        return -Tuning.ENTRANCE_DIST * (1 - easeOut);
    }

    /** 取出并清空事件队列（UI 每帧调用后播放音效）。 */
    public List<GameEvent> drainEvents() {
        if (events.isEmpty()) return List.of();
        List<GameEvent> out = new ArrayList<>(events);
        events.clear();
        return out;
    }

    // ================= 生命周期 =================

    public void startGame() { startGame(false); }

    /**
     * 开始新的一局。
     *
     * @param two 是否双人轮流：两人各自计分，命数共享，每次被击毁换人
     */
    public void startGame(boolean two) {
        twoPlayer = two;
        activePlayer = 0;
        scores[0] = 0;
        scores[1] = 0;
        wave = 1;
        lives = Tuning.START_LIVES;
        nextLifeAt = Tuning.BONUS_LIFE_EVERY;
        flagshipsNextWave = Tuning.BASE_FLAGSHIPS;
        globalTime = 0;
        player = new PlayerShip();
        beginWave(true);
        state = GameState.PLAYING;
        // 开场旋律：原版开局第一件事就是这段 jingle，先于所有战斗音效
        events.add(GameEvent.GAME_START);
    }

    private void beginWave(boolean first) {
        formation = new Formation(flagshipsNextWave, rand);
        enemies.clear();
        enemies.addAll(formation.aliveEnemies());
        enemyBullets.clear();
        effects.clear();
        player.clearBullet();
        player.x = Tuning.WORLD_W / 2.0;
        invuln = first ? 0 : Tuning.RESPAWN_INVULN;
        respawnTimer = 0;
        flagshipSilence = 0;
        waveBanner = first ? 0 : Tuning.WAVE_BANNER;
        escapeTimer = 0;
        // 每波都重新飞入一次：这是原版的过场仪式感（新一波 = 新编队压过来）
        entranceTimer = Tuning.ENTRANCE_TIME;
        // 新编队 = 新的滚动周期：偏移与方向归零，否则上一波的残留偏移会让
        // 编队一入场就是歪的（渲染上是全体平移，玩家会以为出场位置坏了）
        swarmScroll = 0;
        swarmDir = 1;
        swarmScrollAccum = 0;
        scheduler.reset(1.2);
    }

    public void togglePause() {
        if (state == GameState.PLAYING) state = GameState.PAUSED;
        else if (state == GameState.PAUSED) state = GameState.PLAYING;
    }

    // ================= 主步进 =================

    /**
     * 推进一个固定步长。执行顺序见架构文档 §3.2，顺序错了会产生隐蔽 bug。
     */
    public void step(double dt, Input input) {
        // 暂停时逻辑时间完全不前进（需求 A15）
        if (state == GameState.PAUSED) return;

        // 非游玩态只推进过场/复位计时，不动世界
        if (state != GameState.PLAYING && state != GameState.RESPAWNING) {
            return;
        }

        globalTime += dt;

        tickTimers(dt);

        if (state == GameState.RESPAWNING) {
            // 等待复位期间世界继续运转（敌人在动、子弹在飞），只是玩家不可操作、
            // 不参与碰撞。否则玩家会觉得「游戏卡住了 1.5 秒」。
            respawnTimer -= dt;
            updateSwarmScroll(dt);
            updateEnemies(dt);
            updateEnemyBullets(dt);
            updateWave(dt);
            updateEffects(dt);
            if (respawnTimer <= 0) {
                player.x = Tuning.WORLD_W / 2.0;
                player.clearBullet();
                invuln = Tuning.RESPAWN_INVULN;
                state = GameState.PLAYING;
            }
            return;
        }

        updatePlayer(input, dt);            // 1
        updatePlayerBullet(dt);             // 2
        updateDiveScheduler(dt);            // 3
        updateSwarmScroll(dt);              // 4 编队滚动，须在敌人取位之前
        updateEnemies(dt);                  // 5
        updateEnemyBullets(dt);             // 6
        updateCollisions();                 // 7
        updateWave(dt);                     // 8
        updateBonusLife();                  // 9
        updateEffects(dt);                  // 10
    }

    private void tickTimers(double dt) {
        if (invuln > 0) {
            invuln -= dt;
            if (invuln < 0) invuln = 0;
        }
        if (flagshipSilence > 0) {
            flagshipSilence -= dt;
            if (flagshipSilence < 0) flagshipSilence = 0;
        }
        if (waveBanner > 0) {
            waveBanner -= dt;
            if (waveBanner < 0) waveBanner = 0;
        }
        // 背景低音节拍：只在游玩/复位期间走，暂停与标题态不响。
        // 用 while 而非 if，是为了在极端大的 dt 下也不丢拍（步长固定时等价于 if）。
        bassTimer -= dt;
        while (bassTimer <= 0) {
            events.add(GameEvent.BASS_PULSE);
            bassTimer += Tuning.bassInterval(wave);
        }
        // 入场飞入：走到 0 即归位
        if (entranceTimer > 0) {
            entranceTimer -= dt;
            if (entranceTimer < 0) entranceTimer = 0;
        }
    }

    // ---------- 1. 玩家 ----------

    private void updatePlayer(Input input, double dt) {
        player.tickCooldown(dt);

        double dir = 0;
        if (input.left && input.right) {
            // 同时按以最后按下为准，由 UI 保证只置一个；这里退化为不动
            dir = 0;
        } else if (input.left) {
            dir = -1;
        } else if (input.right) {
            dir = 1;
        }
        double beforeX = player.x;
        player.move(dir, dt);
        // 记录真实横向速度，供开火提前量使用（B⑤）。夹紧到边界时
        // 位移会小于 dir*SPEED*dt，用实测位移而非输入方向算，才准。
        playerVx = dt > 1e-9 ? (player.x - beforeX) / dt : 0;

        if (input.fire) {
            if (player.tryFire()) {
                events.add(GameEvent.PLAYER_FIRE);
            }
        }
    }

    // ---------- 2. 玩家子弹 ----------

    private void updatePlayerBullet(double dt) {
        Bullet b = player.bullet;
        if (b == null) return;

        b.y += b.vy * dt;

        // 飞出顶部：释放子弹（C4 的三个出口之一）
        if (b.y + b.h < 0) {
            player.clearBullet();
            return;
        }

        // 命中判定
        for (Enemy e : enemies) {
            if (!e.isAlive()) continue;
            if (b.box().intersects(e.hitBox())) {
                killEnemy(e);
                player.clearBullet();   // C4 出口之二
                return;
            }
        }
    }

    // ---------- 3. 俯冲调度 ----------

    private void updateDiveScheduler(double dt) {
        // 敌人此刻的坐标仍停在上一帧的编队位置，直接脱队即可，无需重定位。
        // 包夹（B④）要知道玩家在哪一侧，自适应（C⑥）要知道近期掉命。
        scheduler.setPlayerX(player.x);
        scheduler.setWave(wave);
        List<Enemy> started = scheduler.update(dt, enemies, formation.aliveCount());
        // 一帧只登记一次：残局全员连续俯冲时会一次返回多只，
        // 逐只登记会让同一个音效重叠播放，听起来像爆音。
        // 同一帧里既有旗舰又有普通蜂时，优先播旗舰音（更重的那个更该被听到）。
        if (!started.isEmpty()) {
            boolean flagship = false;
            for (Enemy e : started) {
                if (e.type.isFlagship()) { flagship = true; break; }
            }
            events.add(flagship ? GameEvent.FLAGSHIP_DIVE : GameEvent.ENEMY_DIVE);
        }
    }

    // ---------- 4. 编队横向滚动（原版 HANDLE_SWARM_MOVEMENT） ----------

    /**
     * 推进编队整体横向滚动：4 帧挪 1px，撞到屏幕边界就反向。
     *
     * <p>边界按<b>当前仍存活的最外侧槽位</b>实时算（而不是固定 ±6px）：
     * 原版 $0988 SET_ALIEN_PRESENCE_FLAGS 就是按列探测哪些列还有外星人，
     * 外层列被打空后编队能走得更远。这是可感知的细节——残局时编队摆得开，
     * 满编时只能小幅晃动。
     */
    private void updateSwarmScroll(double dt) {
        if (formation == null) return;
        // #1 玩家子弹逼近：正对某一列时整队原地不动（原版 $0936-$0988
        // SET_ALIEN_PRESENCE_FLAGS → "make the swarm stand still"）。
        // 清掉累积器，避免解冻瞬间一次性补走好几像素。
        if (bulletPinsSwarm()) {
            swarmScrollAccum = 0;
            return;
        }
        swarmScrollAccum += dt;
        double stepTime = Tuning.SWARM_SCROLL_FRAME_GATE / 60.0;
        // 一帧最多算几步，防止极端 dt 下这次 while 转成大批量位移
        int guard = Tuning.SWARM_SCROLL_FRAME_GATE * 4;
        while (swarmScrollAccum >= stepTime && guard-- > 0) {
            swarmScrollAccum -= stepTime;
            stepSwarmScroll();
        }
        if (swarmScrollAccum > stepTime) swarmScrollAccum = 0;  // 丢弃无法消化的余量
    }

    /**
     * 玩家子弹是否把编队「钉住」（#1，原版 {@code $0936}）。
     *
     * <p><b>为什么必须有纵向门槛</b>：原版用
     * {@code (SWARM_SCROLL_VALUE - PLAYER_BULLET_Y)} 判断子弹已经贴到编队附近；
     * 如果只看横向列，玩家一路按住开火时子弹长期在屏幕下方飞，编队会被
     * 永久钉死——看起来像卡住而不是「被压制」。所以要求子弹已升到编队高度带。
     *
     * <p><b>列粒度</b>：原版按 8px 单元格探测 {@code ALIEN_IN_COLUMN_FLAGS}；
     * 本作槽位列间距是 {@link Tuning#COL_GAP}，取半列宽做容差等价。
     */
    private boolean bulletPinsSwarm() {
        Bullet b = player.bullet;
        if (b == null) return false;

        double lowest = -Double.MAX_VALUE;   // 编队中最低（y 最大）的一只
        boolean columnHit = false;
        for (Enemy e : enemies) {
            if (!e.isAlive() || e.state != EnemyState.FORMATION) continue;
            if (e.y > lowest) lowest = e.y;
        }
        if (lowest == -Double.MAX_VALUE) return false;
        // 还没升到编队下方一个行距内 → 视为「不构成压制」
        if (b.y > lowest + Tuning.ROW_GAP) return false;

        for (Enemy e : enemies) {
            if (!e.isAlive() || e.state != EnemyState.FORMATION) continue;
            if (Math.abs(e.x - b.x) <= Tuning.COL_GAP / 2.0) {
                columnHit = true;
                break;
            }
        }
        return columnHit;
    }

    /** 走一步（1px），越界就贴着边界并翻转方向。 */
    private void stepSwarmScroll() {
        double[] range = swarmScrollRange();
        if (range == null) return;                // 编队空了，不再滚动
        double lo = range[0], hi = range[1];
        if (lo > hi) {                            // 编队比屏幕还宽（理论上不会），原地不动
            swarmScroll = (lo + hi) / 2;
            return;
        }
        swarmScroll += swarmDir * Tuning.SWARM_SCROLL_STEP;
        if (swarmScroll <= lo) {
            swarmScroll = lo;
            swarmDir = 1;
        } else if (swarmScroll >= hi) {
            swarmScroll = hi;
            swarmDir = -1;
        }
    }

    /**
     * 当前还能向左/向右各滚多少像素：{@code [lo, hi]}，均为相对 0 偏移的绝对值。
     *
     * <p>遍历槽位（而不是 {@link #enemies} 快照——那份列表含已死对象，
     * 会把边界永远钉死在满编宽度上）。返回 null 表示没有存活敌人。
     */
    private double[] swarmScrollRange() {
        boolean any = false;
        double leftMost = 0, rightMost = 0;
        for (Slot s : formation.slots()) {
            if (s.isEmpty()) continue;
            double hw = s.occupant.w() / 2;
            double l = s.x - hw, r = s.x + hw;
            if (!any) {
                leftMost = l;
                rightMost = r;
                any = true;
            } else {
                leftMost = Math.min(leftMost, l);
                rightMost = Math.max(rightMost, r);
            }
        }
        if (!any) return null;
        // 左边界 = 让最左敌刚好贴住 x=0；右边界同理
        return new double[] {-leftMost, Tuning.WORLD_W - rightMost};
    }

    // ---------- 5. 敌人状态机 ----------

    private void updateEnemies(double dt) {
        for (Enemy e : enemies) {
            if (!e.isAlive()) continue;

            switch (e.state) {
                case FORMATION: {
                    Slot s = formation.get(e.slotIndex);
                    if (s != null) {
                        e.x = s.x + formationSway();
                        e.y = s.y + entranceOffset()
                                + Math.sin(globalTime * 3 + e.wigglePhase) * 1.2;
                        e.vx = 0;
                    }
                    break;
                }
                case DIVING: {
                    e.diveTimer += dt;
                    double mul = Tuning.waveSpeedMul(wave);

                    // 横向位移分两段，分界线是「离队弧走完没有」。
                    //
                    // 第一段（前 48 帧 ≈ 0.8 秒）：照抄原版 $1E00 表逐帧甩出去再收回。
                    // 这段**不追玩家**——原版蜜蜂离队时本来就是不讲理地画一段弧，
                    // 玩家看到的「先拐出去再扑下来」就是这个。若在这里加收拢项，
                    // 弧会被拉直，等于还是没做。
                    //
                    // 第二段：沿用原来的「正弦摆动 + 朝玩家收拢」追尾。
                    // #3 翻跟头：起翻后整段运动交给圆周，翻完回到起点继续下扑。
                    if (e.loopAngle > 0) {
                        updateLoop(e, dt);
                        break;
                    }

                    double dx;
                    if (e.arcFrame < Tuning.ARC_DX.length) {
                        dx = Tuning.ARC_DX[e.arcFrame] * Tuning.ARC_SPEED * dt;
                        e.arcFrame++;
                        e.x += dx;
                        // 甩到贴边就停住：原版此时走 $0DCC 的「从顶部归队」分支，
                        // 本作没有那条回环，直接截断，免得 sprite 半个出屏。
                        if (e.x < 0) { e.x = 0; dx = 0; }
                        else if (e.x > Tuning.WORLD_W) { e.x = Tuning.WORLD_W; dx = 0; }
                    } else {
                        // 老手更粘人（A③，原版 $0FBE-$101C 的 SortieCount 机制）：
                        // 活过 VETERAN_SORTIES 次俯冲后，每多活一次就把追尾拉力加一档，
                        // 有上限，避免变成「必中」。新手第一只蜜蜂仍是原样。
                        double pull = Tuning.HOME_PULL * veteranPullMul(e);
                        double home = (player.x - e.x) * pull * dt;
                        // 摆动幅度受距离约束：靠近玩家时自动减弱，避免正弦的反向半周
                        // 把敌人推离玩家（否则会看到「冲过来→退回去→再冲」的犹豫感）
                        // 摆动幅度 = 自身风格 × 距离约束。风格随机（有的直冲有的绕弧），
                        // 距离约束保证靠近玩家时摆动衰减，不会出现"冲过去又退回来"。
                        double swayAmp = Math.min(Tuning.SWAY_AMP,
                                Math.abs(player.x - e.x) * Tuning.HOME_PULL * Tuning.SWAY_HOME_RATIO)
                                * e.swayScale * e.type.swayStyle();
                        double sway = Math.sin(e.diveTimer * Tuning.SWAY_FREQ + e.divePhase)
                                * swayAmp * dt;
                        dx = sway + home;
                        e.x += dx;
                    }
                    // 记录真实水平速度，供渲染做俯冲倾斜（见 Enemy#vx）
                    e.vx = dt > 1e-9 ? dx / dt : 0;

                    // 护卫贴身：原版里红蜂全程紧贴旗舰，整支小队一起压下来。
                    // 锁定到「旗舰 + 起飞时偏移」，覆盖上面的自由摆动。
                    if (e.escortOwner != null && e.escortOwner.isAlive()
                            && e.escortOwner.state == EnemyState.DIVING) {
                        e.x = e.escortOwner.x + e.escortOffset;
                        e.vx = e.escortOwner.vx;
                    }

                    // 低空加速扑击（A②，原版 $0E6B-$0E74）：越过 DIVE_RUSH_Y 后
                    // 纵向速度乘以 DIVE_RUSH_MUL，模拟原版接近玩家水平面时
                    // 步进从 1px 提到 1~2px/帧的「最后扑脸」。
                    double rush = e.y > Tuning.DIVE_RUSH_Y ? Tuning.DIVE_RUSH_MUL : 1.0;
                    // #5 纵向支点偏置（近似原版 PivotYValueAdd）：玩家在蜜蜂右侧时
                    // 顺势下沉更急，在左侧时先横向拉开再下来。幅度有界、左右对称。
                    double pivot = 1.0 + (player.x < e.x ? -1 : 1) * Tuning.PIVOT_Y_BIAS;
                    e.y += Tuning.DIVE_BASE_SPEED
                            * mul * e.type.diveSpeedMul() * rush * pivot * dt;

                    // 护卫的纵向也锚定旗舰，否则红蜂(1.0)会比旗舰(0.95)跑得快，
                    // 越飞越靠下，"贴身"变成"散开"。
                    if (e.escortOwner != null && e.escortOwner.isAlive()
                            && e.escortOwner.state == EnemyState.DIVING) {
                        e.y = e.escortOwner.y + e.escortOffsetY;
                    }

                    // #3 起翻：走完离队弧、进入玩家头顶的带内才翻，
                    // 方向朝玩家那一侧（原版 $0F79 判空间、$0FA3 判左右）。
                    //
                    // 「翻不翻」由起飞时的抽签决定（loopPlanned），这里只负责
                    // 「什么时候翻」。不要在这里再掷骰子：每帧掷会把概率累积成
                    // 必然（带内要待十几帧），实测 150 段俯冲 150 次起翻。
                    if (!e.loopDone && e.loopPlanned && e.escortOwner == null
                            && e.arcFrame >= Tuning.ARC_DX.length
                            && e.y > Tuning.LOOP_MIN_Y && e.y < Tuning.LOOP_MAX_Y) {
                        startLoop(e);
                        break;
                    }

                    // 俯冲中才开火（C7），且旗舰被击落后全场短暂停火（C11）
                    //
                    // A① 瞄准才开火 + B⑤ 提前量。
                    //
                    // 原版 $0E54-$0E63：拿蜜蜂的纵深刻度逐次 +$19(25px) 去比
                    // SHOOT_EXACT_X($9D=157)，命中才开火。也就是「下降到玩家附近的
                    // 深度带才允许开火」，且存活行越少、可开火带越宽（$15F4 的
                    // 乘数随空行递增）——死的人越多，蜜蜂开枪越早越凶。
                    //
                    // 但原版子弹是笔直向下的，之所以能打到人，是因为它的追尾
                    // pivot（$116B）在下降过程中已经把横向拉到了玩家附近。
                    // 本作的追尾带正弦摆动，横向并不收敛，所以只照抄「深度带」
                    // 仍然打不中人（实测：静止玩家 60s 被子弹命中 0 次）。
                    // 因此这里直接对「横向是否对准」把关，等效于原版结果。
                    if (e.canFire() && flagshipSilence <= 0) {
                        e.fireTimer -= dt;
                        if (e.fireTimer <= 0 && e.y < Tuning.ENEMY_FIRE_Y_LIMIT
                                && e.y > Tuning.ENEMY_FIRE_Y_NEAR) {
                            double tol = aimTolerance();
                            if (Math.abs(e.x - aimPoint()) <= tol) {
                                e.fireTimer = Tuning.ENEMY_FIRE_MIN
                                        + rand.next() * Tuning.ENEMY_FIRE_RAND;
                                enemyBullets.add(
                                        Bullet.enemyBullet(e.x, e.y + e.h() / 2, wave));
                            }
                        }
                    }

                    // 离开屏幕 → 回归（C6）
                    if (e.y > Tuning.WORLD_H + 20 || e.x < -30 || e.x > Tuning.WORLD_W + 30) {
                        // 残局例外：原版"飞出屏幕后直接从顶部回来继续冲，不再回编队"
                        // （StrategyWiki: "They will not even stop to return to their
                        // formation."）。此前残局也走 RETURNING 归位，节奏比原版松散。
                        if (formation.aliveCount() <= Tuning.ENDGAME_THRESHOLD) {
                            e.x = Math.max(20, Math.min(Tuning.WORLD_W - 20, e.x));
                            e.y = -20;
                            e.diveTimer = 0;
                            e.escorts = 0;
                            for (Enemy o : enemies) {
                                if (o.escortOwner == e) o.escortOwner = null;
                            }
                            break;   // 保持 DIVING，不进 RETURNING
                        }
                        e.state = EnemyState.RETURNING;
                        e.x = Math.max(20, Math.min(Tuning.WORLD_W - 20, e.x));
                        e.y = -20;
                        e.diveTimer = 0;
                        if (e.type.isFlagship()) {
                            e.escorts = 0;
                            // 旗舰离场，护卫不再属于任何目标
                            for (Enemy o : enemies) {
                                if (o.escortOwner == e) o.escortOwner = null;
                            }
                        }
                    }
                    break;
                }
                case RETURNING: {
                    Slot s = formation.get(e.slotIndex);
                    if (s == null || s.isEmpty()) {
                        e.state = EnemyState.DEAD;
                        break;
                    }
                    // 目标用「槽位 + 当前摆动」，否则会飞到静止槽位，
                    // 归位那一帧再被 FORMATION 分支拽到摆动位置，出现 6px 的瞬移。
                    double dx = (s.x + formationSway()) - e.x;
                    double dy = s.y - e.y;
                    double dist = Math.hypot(dx, dy);
                    if (dist < Tuning.RETURN_EPS) {
                        e.x = s.x + formationSway();
                        e.y = s.y;
                        e.state = EnemyState.FORMATION;
                        // 活着飞完一次俯冲 → 老手计数 +1（A③，原版 SortieCount）。
                        // 只在「正常归队」处累加：被击落则对象消失，逃逸走的是
                        // ESCAPING 分支，两者都不该记成「活着飞完」。
                        e.sortieCount++;
                        // 这里不再重置 fireTimer：首发冷却已改由 DiveScheduler.startDive
                        // 在起飞时清零（A① 校准，见该处注释），归队时再摇一个 0.9~1.6s
                        // 只会被下一次起飞立刻覆盖，留着纯属误导。
                        // 归队后不再是「护卫中的目标」，清掉指向它的反向引用，
                        // 否则这些护卫之后被击落会误扣它的 escorts（→ 分值错档）。
                        e.escorts = 0;
                        e.escortsAtDive = 0;
                        for (Enemy o : enemies) {
                            if (o.escortOwner == e) o.escortOwner = null;
                        }
                    } else {
                        double sp = Tuning.RETURN_SPEED * dt;
                        e.x += dx / dist * sp;
                        e.y += dy / dist * sp;
                        // 回归也记录速度：飞回时身体跟着朝向倾斜，比直挺挺平移自然
                        e.vx = dt > 1e-9 ? (dx / dist * sp) / dt : 0;
                    }
                    break;
                }
                case ESCAPING: {
                    e.y -= Tuning.ESCAPE_SPEED * dt;
                    e.vx = 0;
                    if (e.y < -40) {
                        e.state = EnemyState.DEAD;
                        flagshipsNextWave = Math.min(
                                Tuning.MAX_FLAGSHIPS, flagshipsNextWave + 1);
                        Slot s = formation.get(e.slotIndex);
                        if (s != null) s.occupant = null;
                    }
                    break;
                }
                default:
                    break;
            }
        }
    }

    // ---------- 5b. 蜂群智力辅助（A①②③ / B⑤） ----------

    /**
     * 老手追尾倍率（A③，原版 {@code $0FBE-$101C}）。
     *
     * <p>原版用 {@code SortieCount} 记「这架活过了几次俯冲」，超过 4 次后每帧
     * 把 {@code PivotYValue} 朝玩家挪 1px。这里折成拉力倍率：飞得越久越贴脸。
     *
     * <p>倍率封顶 {@link Tuning#VETERAN_PULL_MAX}，否则一只无限活命的蜜蜂
     * 会把追尾拉力拉成「必中」，玩家只能靠清图解决。
     */
    private double veteranPullMul(Enemy e) {
        int extra = e.sortieCount - Tuning.VETERAN_SORTIES;
        if (extra <= 0) return 1.0;
        return Math.min(Tuning.VETERAN_PULL_MAX,
                1.0 + extra * Tuning.VETERAN_PULL_PER_SORTIE);
    }

    /**
     * 开火的瞄准点（B⑤）：玩家当前位置 + 一点速度提前量。
     *
     * <p>原版不预判（{@code $0E54} 只按纵深判断能不能开枪）；这里的提前量是
     * 明确的新增增强，理由见 {@link Tuning#AIM_LEAD_SEC}：不给提前量的话，
     * 玩家只要一直左右晃，敌弹就永远打空，AI 看起来是死的。
     */
    private double aimPoint() {
        double lead = playerVx * Tuning.AIM_LEAD_SEC;
        double max = Tuning.AIM_LEAD_MAX;
        if (lead > max) lead = max;
        if (lead < -max) lead = -max;
        return player.x + lead;
    }

    /**
     * 瞄准容差（A①）：蜜蜂横向离瞄准点多近才允许开火。
     *
     * <p>原版 {@code $0E54-$0E63} 的容差随编队行数减少而放宽（死得越多、
     * 越远就能开火）。这里等价地挂在存活数上：清图过半后容差变大，
     * 残局里的少量蜜蜂也能有效开枪，而不是全挤到玩家头顶才打。
     */
    private double aimTolerance() {
        int total = Math.max(1, formation.size());
        return Tuning.enemyAimTolerance((double) formation.aliveCount() / total);
    }

    // ---------- 6. 敌弹 ----------

    private void updateEnemyBullets(double dt) {
        for (Bullet b : enemyBullets) {
            b.y += b.vy * dt;
        }
        enemyBullets.removeIf(b -> b.y > Tuning.WORLD_H + 10);
    }

    // ---------- 7. 碰撞 ----------

    private void updateCollisions() {
        if (invuln > 0 || state == GameState.RESPAWNING) return;

        Rect pbox = player.hitBox();

        for (Enemy e : enemies) {
            if (!e.isAlive()) continue;
            if (e.state == EnemyState.ESCAPING) continue;
            if (pbox.intersects(e.hitBox())) {
                playerDie();
                return;
            }
        }
        for (Bullet b : enemyBullets) {
            if (pbox.intersects(b.box())) {
                playerDie();
                return;
            }
        }
    }

    // ---------- 8. 波次 ----------

    private void updateWave(double dt) {
        if (waveBanner > 0) return;

        // 清场判定只看槽位：俯冲/回归中的敌人仍占着槽位，因此不会被误判为清场。
        if (formation.isCleared()) {
            wave++;
            beginWave(false);
            return;
        }

        // 逃逸（C14）：残局仍有旗舰在编队，超时则飞走
        int alive = formation.aliveCount();
        if (alive <= Tuning.ESCAPE_REMAIN_THRESHOLD) {
            boolean anyFlagInFormation = false;
            for (Enemy e : enemies) {
                if (e.isAlive() && e.type.isFlagship()
                        && e.state == EnemyState.FORMATION) {
                    anyFlagInFormation = true;
                    break;
                }
            }
            if (anyFlagInFormation) {
                escapeTimer += dt;
                if (escapeTimer >= Tuning.ESCAPE_TIMEOUT) {
                    for (Enemy e : enemies) {
                        if (e.isAlive() && e.type.isFlagship()
                                && e.state == EnemyState.FORMATION) {
                            e.state = EnemyState.ESCAPING;
                        }
                    }
                    escapeTimer = 0;
                }
            } else {
                escapeTimer = 0;
            }
        } else {
            escapeTimer = 0;
        }
    }

    // ---------- 9. 奖励命 ----------

    private void updateBonusLife() {
        // 双人时按两人合计分判定：命既然是共享的，加命阈值也应该按合力推进，
        // 否则轮流上场会让每个人都从头攒一遍 7000 分，奖励命几乎不可能触发。
        while (scores[0] + scores[1] >= nextLifeAt) {
            lives++;
            nextLifeAt += Tuning.BONUS_LIFE_EVERY;
            events.add(GameEvent.BONUS_LIFE);
        }
    }

    // ---------- 10. 粒子 ----------

    private void updateEffects(double dt) {
        for (Effect p : effects) {
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.life -= dt;
        }
        effects.removeIf(p -> p.life <= 0);
    }

    // ================= 击杀与死亡 =================

    private void killEnemy(Enemy e) {
        int pts = Scoring.scoreOf(e);

        // 只在「这只红蜂确实是某旗舰的护卫」时才扣护卫数（需求 C10）。
        // 红蜂自己单飞时不该影响任何旗舰的分值。
        if (e.escortOwner != null && e.escortOwner.isAlive() && e.escortOwner.escorts > 0) {
            e.escortOwner.escorts--;
        }
        e.escortOwner = null;

        boolean wasFlagshipDiving = e.type.isFlagship() && e.state == EnemyState.DIVING;

        e.state = EnemyState.DEAD;
        Slot s = formation.get(e.slotIndex);
        if (s != null) s.occupant = null;

        scores[activePlayer] += pts;
        if (scores[activePlayer] > hiScore) hiScore = scores[activePlayer];

        // 击落俯冲旗舰 → 其他俯冲者短暂停火（C11）
        if (wasFlagshipDiving) {
            flagshipSilence = Tuning.FLAGSHIP_SILENCE;
            // #4 蜂群受惊：一段时间内不放新蜜蜂离队（原版 $127F / $1688）。
            // 与上面的「停火」是两条独立机制：停火管已经飞出来的，受惊管还没出来的。
            scheduler.noteFlagshipKilled();
        }

        spawnBurst(e.x, e.y, colorFor(e.type));
        events.add(e.type.isFlagship() ? GameEvent.FLAGSHIP_HIT : GameEvent.ENEMY_HIT);
    }

    private int colorFor(EnemyType t) {
        switch (t) {
            case BLUE: return 1;
            case PURPLE: return 2;
            case RED: return 3;
            case FLAGSHIP: return 4;
            default: return 0;
        }
    }

    private void spawnBurst(double x, double y, int color) {
        for (int i = 0; i < Tuning.EFFECT_PARTICLES; i++) {
            double a = rand.next() * Math.PI * 2;
            double sp = 30 + rand.next() * 60;
            effects.add(new Effect(x, y, Math.cos(a) * sp, Math.sin(a) * sp,
                    Tuning.EFFECT_LIFE, color));
        }
    }

    /**
     * 玩家被击毁的爆炸：粒子更多、更大、更慢、更持久。
     *
     * <p>和敌人爆炸共用 {@link Effect}，但玩家是"大炮被炸毁"，必须一眼看出
     * 比打死一只蜜蜂严重。三层粒子叠加：外圈大块碎片、中圈、内核亮斑。
     */
    private void spawnPlayerBurst() {
        double px = player.x, py = player.y;
        // 外圈：大块碎片，飞得远、留得久
        for (int i = 0; i < Tuning.PLAYER_BURST_PARTICLES; i++) {
            double a = rand.next() * Math.PI * 2;
            double sp = 25 + rand.next() * 55;
            effects.add(new Effect(px, py, Math.cos(a) * sp, Math.sin(a) * sp,
                    Tuning.PLAYER_BURST_LIFE, 5, 3));
        }
        // 内圈：小而快的火星
        for (int i = 0; i < Tuning.EFFECT_PARTICLES; i++) {
            double a = rand.next() * Math.PI * 2;
            double sp = 60 + rand.next() * 90;
            effects.add(new Effect(px, py, Math.cos(a) * sp, Math.sin(a) * sp,
                    Tuning.PLAYER_BURST_LIFE * 0.6, 5, 2));
        }
        // 核心：原地一团亮斑，衰减最快，做出"闪光"感
        for (int i = 0; i < 6; i++) {
            double a = rand.next() * Math.PI * 2;
            double sp = 8 + rand.next() * 18;
            effects.add(new Effect(px, py, Math.cos(a) * sp, Math.sin(a) * sp,
                    Tuning.PLAYER_BURST_LIFE * 0.35, 5, 4));
        }
    }

    private void playerDie() {
        lives--;
        scheduler.notePlayerDeath();   // C⑥：告诉调度器玩家刚挨打，放宽俯冲节奏
        player.clearBullet();          // C4 出口之三：死亡必须释放子弹
        enemyBullets.clear();
        spawnPlayerBurst();
        events.add(GameEvent.PLAYER_DIE);

        if (lives <= 0) {
            // 收尾时两人分数都可能是历史最高（2P 刚超过 1P 就全灭）
            if (scores[0] > hiScore) hiScore = scores[0];
            if (scores[1] > hiScore) hiScore = scores[1];
            state = GameState.GAME_OVER;
        } else {
            // 双人轮流：一次被击毁就换对方上场（原版「轮流」的意思）。
            // 只切下标，不动分数——各自的 scores 槽位本来就分开放着。
            if (twoPlayer) activePlayer ^= 1;
            state = GameState.RESPAWNING;
            respawnTimer = Tuning.RESPAWN_DELAY;
        }
    }

    // ================= 测试辅助 =================

    /** 仅供自测：直接让某只蜜蜂带护卫俯冲。 */
    /** 起翻：锁定圆心与方向，{@code loopAngle > 0} 即表示正在翻跟头。 */
    private void startLoop(Enemy e) {
        e.loopCx = e.x;
        e.loopCy = e.y;
        e.loopR = Tuning.LOOP_RADIUS;
        e.loopDir = player.x < e.x ? -1 : 1;   // 朝玩家那一侧翻
        e.loopAngle = 1e-6;
        e.loopDone = true;
    }

    /** 圆周推进一帧：从起点出发绕一圈回到起点，之后继续下扑。 */
    private void updateLoop(Enemy e, double dt) {
        e.loopAngle += (2 * Math.PI / Tuning.LOOP_DURATION) * dt;
        if (e.loopAngle >= 2 * Math.PI) {
            e.x = e.loopCx;
            e.y = e.loopCy;
            e.vx = 0;
            e.loopAngle = 0;
            return;
        }
        double a = e.loopAngle * e.loopDir;
        double nx = e.loopCx + Math.sin(a) * e.loopR;
        double ny = e.loopCy - (1 - Math.cos(a)) * e.loopR;
        e.vx = dt > 1e-9 ? (nx - e.x) / dt : 0;
        e.x = nx;
        e.y = ny;
    }

    void debugStartLoop(Enemy e) {
        startLoop(e);
    }

    void debugStartDive(Enemy e) {
        scheduler.startDive(e, enemies);
    }

    /** 仅供自测：强制把世界置为某状态。 */
    void debugSetState(GameState s) {
        state = s;
    }

    /** 仅供自测：清空无敌，便于测死亡。 */
    void debugClearInvuln() {
        invuln = 0;
    }

    /** 仅供自测：直接击毁某只敌人，走真实计分路径。 */
    void debugKill(Enemy e) {
        killEnemy(e);
    }

    /** 仅供自测：直接设置当前玩家的分数，用于测奖励命阈值。 */
    void debugSetScore(int v) {
        scores[activePlayer] = v;
    }

    /** 仅供自测：直接设置命数。 */
    void debugSetLives(int v) {
        lives = v;
    }

    /** 仅供自测：强制下一波旗舰数。 */
    void debugSetFlagshipsNextWave(int v) {
        flagshipsNextWave = v;
    }

    /** 仅供自测：把玩家移到指定 x。 */
    void debugMovePlayerTo(double x) {
        player.x = x;
    }

    /** 仅供自测：立即重开本波，不影响分数。 */
    void debugRestartWave(int flagshipCount) {
        flagshipsNextWave = flagshipCount;
        beginWave(true);
    }

    /**
     * 仅供自测/探针：直接把波次设成某个值。
     *
     * <p>翻跟头概率随波次递增（{@link Tuning#loopChance}），要验证「越到后面越多」
     * 就得跨波次取样。而真实推进波次要打完一整波，探针跑不动——这个入口只改计数，
     * 与 {@link #debugRestartWave} 配合使用即等价于「跳到第 N 波」。
     */
    void debugSetWave(int w) {
        wave = Math.max(1, w);
    }

    /** 仅供自测：直接打死玩家，走真实死亡路径。 */
    void debugKillPlayer() {
        invuln = 0;
        playerDie();
    }
}
