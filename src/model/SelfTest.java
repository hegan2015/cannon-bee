package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 无头自测：需求 §6 的 A1–A16 逐条落成断言。
 *
 * <p>用法：{@code ./run.sh --test}，退出码 0 表示全绿。
 * 每个用例都<b>走真实逻辑路径</b>（调 step / debugKill），不绕过规则，
 * 否则测的是「测试代码」而不是「游戏」。
 */
public final class SelfTest {

    private SelfTest() {}

    public static void main(String[] args) {
        Asserts.resetCounters();

        a1_formation();
        a2_playerHorizontalOnly();
        a3_singleBullet();
        a4_stateMachine();
        a5_onlyDivingFires();
        a6_returnToSlot();
        a7_baseScoring();
        a8_flagshipTiers();
        a9_flagshipSilence();
        a10_diveCadence();
        a11_waveAdvance();
        a12_escapeAccumulates();
        a13_deathAndGameOver();
        a14_bonusLife();
        a15_pauseFreezes();
        a16_deterministicFullWave();
        a17_diveSoundEvent();
        a18_diveNoBacktrack();
        a19_diveSwayVaries();
        a20_playerExplosion();
        a21_bassPulse();
        a22_entranceFlyIn();
        a23_diveLean();
        a24_typeDiveDifferences();
        a25_escortTightProximity();
        a26_twoPlayerAlternates();
        a27_twoPlayerBonusLifeByTotal();
        a28_gameStartEvent();
        a29_swarmScroll();
        a30_arcBreakoff();
        a31_sortieAccumulates();
        a32_adaptiveDifficulty();
        a33_aimGatedFire();
        a34_pincerTwoSides();
        a35_lowAltitudeRush();
        a36_aimLead();
        a37_diveFlankAlternates();
        a38_flagshipGatesRedAliens();
        a39_diveCapGrowsWithWave();
        a40_flagshipKillShocksSwarm();
        a41_bulletPinsSwarm();
        a42_loopAndPivot();
        a43_loopRolledOncePerDive();

        System.out.println();
        System.out.println("PASS " + Asserts.passed() + " / FAIL " + Asserts.failed());
        if (Asserts.failed() > 0) {
            System.exit(1);
        }
    }

    // ---------- 工具 ----------

    private static World freshWorld() {
        World w = new World(12345L);
        w.startGame();
        return w;
    }

    /** 跑 n 秒，输入不变。 */
    private static void run(World w, double seconds, Input in) {
        int steps = (int) Math.round(seconds * 60);
        for (int i = 0; i < steps; i++) w.step(1.0 / 60, in);
    }

    private static void section(String name) {
        System.out.println();
        System.out.println("== " + name + " ==");
    }

    // ---------- A1 ----------

    private static void a1_formation() {
        section("A1 战场与编队构成");
        Asserts.eq("战场宽 224", Tuning.WORLD_W, 224);
        Asserts.eq("战场高 256", Tuning.WORLD_H, 256);

        Formation f = new Formation(Tuning.BASE_FLAGSHIPS, new Rand(1));
        Asserts.eq("编队总数 46", f.size(), 46);
        Asserts.eq("旗舰 2", f.formationCount(EnemyType.FLAGSHIP), 2);
        Asserts.eq("红蜂 6", f.formationCount(EnemyType.RED), 6);
        Asserts.eq("紫蜂 8", f.formationCount(EnemyType.PURPLE), 8);
        Asserts.eq("蓝蜂 30", f.formationCount(EnemyType.BLUE), 30);

        // 6 行：用 y 值去重验证
        long rows = f.slots().stream().map(s -> Math.round(s.y)).distinct().count();
        Asserts.eq("编队 6 行", rows, 6);
    }

    // ---------- A2 ----------

    private static void a2_playerHorizontalOnly() {
        section("A2 炮台只能左右");
        World w = freshWorld();
        double y0 = w.player().y;

        run(w, 1.0, Input.of(false, true, false));
        double xRight = w.player().x;
        Asserts.eq("玩家 y 不随输入变化", w.player().y, y0, 1e-9);
        Asserts.that("向右真的移动了", xRight > Tuning.WORLD_W / 2.0,
                "x=" + xRight);

        run(w, 2.0, Input.of(false, true, false));
        Asserts.atMost("右边界夹紧",
                w.player().x, Tuning.WORLD_W - Tuning.PLAYER_W / 2.0 + 1e-6);

        run(w, 3.0, Input.of(true, false, false));
        Asserts.atLeast("左边界夹紧", w.player().x, Tuning.PLAYER_W / 2.0 - 1e-6);
    }

    // ---------- A3 ----------

    private static void a3_singleBullet() {
        section("A3 同屏仅 1 发");
        World w = freshWorld();
        w.debugClearInvuln();

        // 连按 30 帧开火，只应产生 1 发
        run(w, 0.5, Input.of(false, false, true));
        Asserts.that("在场时无法再发", w.player().bullet != null,
                "bullet 应为非 null");

        // 让子弹飞出顶部后应能再发
        Bullet first = w.player().bullet;
        // 加速：直接把子弹推到顶部以外
        first.y = -100;
        w.step(1.0 / 60, Input.none());
        Asserts.that("飞出顶部后子弹释放", w.player().bullet == null,
                "bullet 仍非 null");

        w.step(1.0 / 60, Input.of(false, false, true));
        Asserts.that("释放后可立即再发", w.player().bullet != null,
                "再发失败");
    }

    // ---------- A4 ----------

    private static void a4_stateMachine() {
        section("A4 蜜蜂状态机全链路");
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.BLUE);
        Asserts.that("初始在编队", e.state == EnemyState.FORMATION, e.state.name());

        w.debugStartDive(e);
        Asserts.that("脱队后 DIVING", e.state == EnemyState.DIVING, e.state.name());

        // 推到屏幕外，应转 RETURNING
        e.y = Tuning.WORLD_H + 50;
        w.step(1.0 / 60, Input.none());
        Asserts.that("出界后 RETURNING", e.state == EnemyState.RETURNING, e.state.name());

        // 足够时间飞回槽位
        run(w, 6.0, Input.none());
        Asserts.that("最终回到 FORMATION", e.state == EnemyState.FORMATION, e.state.name());
        Slot s = w.formation().get(e.slotIndex);
        // 编队整体在横向滚动（World.formationSway = 原版 1px/4帧 的滚动偏移），
        // 归位目标是「槽位 + 当前滚动偏移」，按偏移后的位置核对，而不是槽位原始 x。
        Asserts.eq("回到原槽位 x", e.x, s.x + w.formationSway(), 1.0);
        // 编队悬停有 ±1.2px 的上下浮动（见 World.updateEnemies），容差要覆盖它
        Asserts.eq("回到原槽位 y", e.y, s.y, 2.0);
    }

    // ---------- A5 ----------

    private static void a5_onlyDivingFires() {
        section("A5 只有俯冲中才开火");
        // 编队状态下 canFire 必须为 false
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.BLUE);
        Asserts.that("编队中不可开火", !e.canFire(), "canFire=true");

        e.state = EnemyState.DIVING;
        Asserts.that("俯冲中可开火", e.canFire(), "canFire=false");

        e.state = EnemyState.RETURNING;
        Asserts.that("回归中不可开火", !e.canFire(), "canFire=true");

        // 行为验证：长时间无人俯冲（把调度器压住）不应产生敌弹
        World w2 = freshWorld();
        // 让所有敌人保持编队，同时把玩家放在中间不挡子弹
        // 通过把敌弹列表每帧清空无法测——改为直接检查：仅编队时敌弹为 0
        // 这里取一个短暂窗口，此时调度器尚未触发（首帧 delay=1.2s）
        run(w2, 1.0, Input.none());
        Asserts.eq("开局 1s 内无敌弹", w2.enemyBullets().size(), 0);
    }

    // ---------- A6 ----------

    private static void a6_returnToSlot() {
        section("A6 出界后从顶部回归");
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.PURPLE);
        w.debugStartDive(e);
        e.y = Tuning.WORLD_H + 50;
        w.step(1.0 / 60, Input.none());

        Asserts.that("已进入 RETURNING", e.state == EnemyState.RETURNING, e.state.name());
        Asserts.that("从顶部开始回归", e.y < 0, "y=" + e.y);

        run(w, 8.0, Input.none());
        Asserts.that("回到编队", e.state == EnemyState.FORMATION, e.state.name());
    }

    // ---------- A7 ----------

    private static void a7_baseScoring() {
        section("A7 三型基础计分");
        // 期望值写字面量而非引用 Tuning 常量：否则改了常量测试会跟着一起变，等于没测
        checkScore(EnemyType.BLUE, EnemyState.FORMATION, 30);
        checkScore(EnemyType.BLUE, EnemyState.DIVING, 60);
        checkScore(EnemyType.PURPLE, EnemyState.FORMATION, 40);
        checkScore(EnemyType.PURPLE, EnemyState.DIVING, 80);
        checkScore(EnemyType.RED, EnemyState.FORMATION, 50);
        checkScore(EnemyType.RED, EnemyState.DIVING, 100);
    }

    private static void checkScore(EnemyType type, EnemyState st, int expected) {
        World w = freshWorld();
        Enemy e = findByType(w, type);
        if (e == null) {
            Asserts.fail(type + " 存在", "找不到该类型");
            return;
        }
        e.state = st;
        int before = w.score();
        w.debugKill(e);
        Asserts.eq(type + "/" + st + " 得 " + expected, w.score() - before, expected);
    }

    // ---------- A8 ----------

    private static void a8_flagshipTiers() {
        section("A8 旗舰四档计分");

        // 编队中 60
        World w0 = freshWorld();
        Enemy f0 = findByType(w0, EnemyType.FLAGSHIP);
        Asserts.eq("编队中旗舰 60", Scoring.scoreOf(f0), 60);

        // 单独俯冲 150
        World w1 = freshWorld();
        Enemy f1 = findByType(w1, EnemyType.FLAGSHIP);
        f1.state = EnemyState.DIVING;
        f1.escorts = 0;
        f1.escortsAtDive = 0;
        Asserts.eq("单独俯冲 150", Scoring.scoreOf(f1), 150);

        // 带 1 护卫 200
        World w2 = freshWorld();
        Enemy f2 = findByType(w2, EnemyType.FLAGSHIP);
        f2.state = EnemyState.DIVING;
        f2.escorts = 1;
        f2.escortsAtDive = 1;
        Asserts.eq("带 1 护卫 200", Scoring.scoreOf(f2), 200);

        // 带 2 护卫且都活着 300
        World w3 = freshWorld();
        Enemy f3 = findByType(w3, EnemyType.FLAGSHIP);
        f3.state = EnemyState.DIVING;
        f3.escorts = 2;
        f3.escortsAtDive = 2;
        Asserts.eq("带 2 护卫 300", Scoring.scoreOf(f3), 300);

        // 起飞带 2 个但都被打掉 → 800（必须走真实起飞路径才能建立护卫引用）
        World w4 = freshWorld();
        Enemy f4 = findByType(w4, EnemyType.FLAGSHIP);
        w4.debugStartDive(f4);
        Asserts.eq("旗舰起飞时带 2 只护卫", f4.escorts, 2);
        Asserts.eq("escortsAtDive 记录为 2", f4.escortsAtDive, 2);
        // 走真实路径：打掉两只护卫
        int killed = 0;
        for (Enemy e : new ArrayList<>(w4.enemies())) {
            if (e.type.isEscortSource() && e.escortOwner == f4) {
                w4.debugKill(e);
                killed++;
            }
        }
        Asserts.eq("击落 2 只护卫", killed, 2);
        Asserts.eq("护卫全灭后 escorts=0", f4.escorts, 0);
        Asserts.eq("护卫全灭后 800", Scoring.scoreOf(f4), 800);
    }

    // ---------- A9 ----------

    private static void a9_flagshipSilence() {
        section("A9 击落俯冲旗舰后全场停火");
        World w = freshWorld();
        Enemy flag = findByType(w, EnemyType.FLAGSHIP);
        flag.state = EnemyState.DIVING;
        flag.escorts = 0;
        flag.escortsAtDive = 0;

        w.debugKill(flag);
        Asserts.that("停火计时已启动", w.flagshipSilence() > 0,
                "silence=" + w.flagshipSilence());

        // 2s 后应归零
        run(w, Tuning.FLAGSHIP_SILENCE + 0.3, Input.none());
        Asserts.eq("2s 后停火结束", w.flagshipSilence(), 0.0, 1e-6);
    }

    // ---------- A10 ----------

    private static void a10_diveCadence() {
        section("A10 俯冲间隔递减 / 残局全员俯冲");

        double g30 = DiveScheduler.gapFor(40);
        double g20 = DiveScheduler.gapFor(25);
        double g10 = DiveScheduler.gapFor(15);
        double g3 = DiveScheduler.gapFor(5);
        Asserts.that("间隔随剩余数递减",
                g30 > g20 && g20 > g10 && g10 > g3,
                g30 + " > " + g20 + " > " + g10 + " > " + g3);

        // 残局：剩余 2 只非旗舰时，应立即全员俯冲
        World w = freshWorld();
        List<Enemy> all = new ArrayList<>(w.enemies());
        // 先记下要保留的两只非旗舰（编队前两只恰好是旗舰，不能选它们）
        Enemy keepA = null, keepB = null;
        for (Enemy e : all) {
            if (!e.type.isFlagship()) {
                if (keepA == null) keepA = e;
                else if (keepB == null) { keepB = e; break; }
            }
        }
        for (Enemy e : all) {
            if (e != keepA && e != keepB) {
                e.state = EnemyState.DEAD;
                Slot s = w.formation().get(e.slotIndex);
                if (s != null) s.occupant = null;
            }
        }
        w.step(1.0 / 60, Input.none());
        Asserts.that("残局 a 立即俯冲", keepA.state == EnemyState.DIVING, keepA.state.name());
        Asserts.that("残局 b 立即俯冲", keepB.state == EnemyState.DIVING, keepB.state.name());

        // 但旗舰在残局必须留守编队，否则永远累计不到逃逸计时（C14）
        World wf = freshWorld();
        Enemy flag = findByType(wf, EnemyType.FLAGSHIP);
        for (Enemy e : new ArrayList<>(wf.enemies())) {
            if (e != flag) wf.debugKill(e);
        }
        wf.step(1.0 / 60, Input.none());
        Asserts.that("残局旗舰留守编队", flag.state == EnemyState.FORMATION, flag.state.name());
    }

    // ---------- A11 ----------

    private static void a11_waveAdvance() {
        section("A11 清场进入下一波");
        World w = freshWorld();
        int wave0 = w.wave();

        // 全部打掉
        for (Enemy e : new ArrayList<>(w.enemies())) {
            if (e.isAlive()) w.debugKill(e);
        }
        // 过场期间不计，推进过 banner
        run(w, Tuning.WAVE_BANNER + 0.2, Input.none());

        Asserts.eq("波次 +1", w.wave(), wave0 + 1);
        Asserts.eq("新一波重新填满 46", w.aliveCount(), 46);

        // 速度封顶
        Asserts.eq("波次 1 倍率 1.0", Tuning.waveSpeedMul(1), 1.0, 1e-9);
        Asserts.eq("波次 5 倍率 1.24", Tuning.waveSpeedMul(5), 1.24, 1e-9);
        Asserts.eq("封顶 1.8", Tuning.waveSpeedMul(100), 1.8, 1e-9);
    }

    // ---------- A12 ----------

    private static void a12_escapeAccumulates() {
        section("A12 旗舰逃逸累加");
        World w = freshWorld();
        Asserts.eq("初始下一波旗舰 2", w.flagshipsNextWave(), 2);

        // 只留 1 只旗舰在编队，其余全部清掉 → 触发残局逃逸
        Enemy flag = findByType(w, EnemyType.FLAGSHIP);
        for (Enemy e : new ArrayList<>(w.enemies())) {
            if (e != flag && e.isAlive()) w.debugKill(e);
        }
        // 让玩家远离，避免撞死
        w.debugMovePlayerTo(Tuning.PLAYER_W);

        // 逃逸超时 12s
        run(w, Tuning.ESCAPE_TIMEOUT + 1.0, Input.none());
        // 再给上升离场的时间
        run(w, 3.0, Input.none());

        Asserts.eq("下一波旗舰数 +1", w.flagshipsNextWave(), 3);

        // 上限 10
        w.debugSetFlagshipsNextWave(10);
        w.debugRestartWave(10);
        Asserts.eq("旗舰上限 10", w.formation().formationCount(EnemyType.FLAGSHIP), 10);
        Asserts.eq("10 旗舰时总数 54", w.aliveCount(), 54);
    }

    // ---------- A13 ----------

    private static void a13_deathAndGameOver() {
        section("A13 掉命与 GAME_OVER");
        World w = freshWorld();
        int lives0 = w.lives();

        w.debugKillPlayer();
        Asserts.eq("掉一条命", w.lives(), lives0 - 1);
        Asserts.that("进入 RESPAWNING", w.state() == GameState.RESPAWNING,
                w.state().name());

        // 复位
        run(w, Tuning.RESPAWN_DELAY + 0.2, Input.none());
        Asserts.that("复位回 PLAYING", w.state() == GameState.PLAYING,
                w.state().name());
        Asserts.that("复位后有短暂无敌", w.isInvulnerable(), "invuln=0");

        // 命数耗尽
        World w2 = freshWorld();
        w2.debugSetLives(1);
        w2.debugKillPlayer();
        Asserts.that("命尽进 GAME_OVER", w2.state() == GameState.GAME_OVER,
                w2.state().name());
    }

    // ---------- A14 ----------

    private static void a14_bonusLife() {
        section("A14 7000 分奖励命");
        World w = freshWorld();
        int lives0 = w.lives();

        w.debugSetScore(Tuning.BONUS_LIFE_EVERY - 1);
        w.step(1.0 / 60, Input.none());
        Asserts.eq("6999 分不加命", w.lives(), lives0);

        w.debugSetScore(Tuning.BONUS_LIFE_EVERY);
        w.step(1.0 / 60, Input.none());
        Asserts.eq("7000 分加一命", w.lives(), lives0 + 1);

        w.debugSetScore(Tuning.BONUS_LIFE_EVERY * 2);
        w.step(1.0 / 60, Input.none());
        Asserts.eq("14000 分再加一命", w.lives(), lives0 + 2);
    }

    // ---------- A15 ----------

    private static void a15_pauseFreezes() {
        section("A15 暂停冻结逻辑时间");
        World w = freshWorld();
        run(w, 0.5, Input.none());
        double t0 = w.globalTime();
        double x0 = w.player().x;

        w.togglePause();
        Asserts.that("已暂停", w.state() == GameState.PAUSED, w.state().name());

        run(w, 1.0, Input.of(false, true, false));
        Asserts.eq("暂停时时间不动", w.globalTime(), t0, 1e-9);
        Asserts.eq("暂停时玩家不动", w.player().x, x0, 1e-9);

        w.togglePause();
        Asserts.that("恢复后 PLAYING", w.state() == GameState.PLAYING, w.state().name());
        run(w, 0.2, Input.none());
        Asserts.that("恢复后时间继续", w.globalTime() > t0,
                "t=" + w.globalTime());
    }

    // ---------- A16 ----------

    private static void a16_deterministicFullWave() {
        section("A16 确定性脚本跑完整轮");

        // 同一颗种子跑两遍，结果必须完全一致
        Outcome o1 = autoPlay(777L);
        Outcome o2 = autoPlay(777L);
        Asserts.eq("同种子波次一致", o1.wave, o2.wave);
        Asserts.eq("同种子分数一致", o1.score, o2.score);
        Asserts.eq("同种子剩余一致", o1.alive, o2.alive);

        // 脚本足够强应能推进至少一波
        Asserts.that("脚本能推进波次", o1.wave >= 2,
                "wave=" + o1.wave + " alive=" + o1.alive);
    }

    /**
     * 附加用例（不属需求 A1–A16）：俯冲要真的发出音效事件。
     *
     * <p>光有 {@code SoundPlayer.enemyDive()} 不算数——内核不登记事件，
     * UI 就永远收不到，功能等于没接。这里从世界侧验证事件确实产生。
     */
    private static void a17_diveSoundEvent() {
        section("A17 俯冲音效事件（附加）");

        // 1) 正常调度周期内，应至少登记一次俯冲事件
        //    （普通蜂 ENEMY_DIVE / 旗舰 FLAGSHIP_DIVE 都算——首只被选中
        //     的是旗舰还是普通蜂取决于随机，不该因此判失败）
        World w = freshWorld();
        w.drainEvents();
        boolean sawDive = false;
        for (int i = 0; i < 60 * 5 && !sawDive; i++) {
            w.step(1.0 / 60, Input.none());
            for (GameEvent ev : w.drainEvents()) {
                if (ev == GameEvent.ENEMY_DIVE || ev == GameEvent.FLAGSHIP_DIVE) sawDive = true;
            }
        }
        Asserts.that("俯冲会登记俯冲音效事件", sawDive, "5s 内未收到");

        // 2) 残局全员同时俯冲时，一帧也只能登记一次（否则音效叠成爆音）
        World w2 = freshWorld();
        java.util.List<Enemy> keep = new java.util.ArrayList<>();
        for (Enemy e : w2.enemies()) {
            if (e.isAlive() && !e.type.isFlagship() && keep.size() < 2) keep.add(e);
        }
        for (Enemy e : w2.enemies()) {
            if (e.isAlive() && !keep.contains(e)) w2.debugKill(e);
        }
        Asserts.eq("残局只剩 2 只", w2.aliveCount(), 2);

        w2.drainEvents();
        w2.step(1.0 / 60, Input.none());

        int diveEvents = 0;
        for (GameEvent ev : w2.drainEvents()) {
            if (ev == GameEvent.ENEMY_DIVE) diveEvents++;
        }
        int divers = 0;
        for (Enemy e : w2.enemies()) {
            if (e.isAlive() && e.state == EnemyState.DIVING) divers++;
        }
        Asserts.that("残局多人同时俯冲", divers >= 2, "divers=" + divers);
        Asserts.eq("一帧只登记一次俯冲音", diveEvents, 1);

        // 3) 旗舰俯冲必须走专属事件，否则"蜂王声音加强"就是空话
        World w3 = freshWorld();
        int kept = 0;
        for (Enemy e : w3.enemies()) {
            if (!e.isAlive()) continue;
            boolean isFlag = e.type.isFlagship();
            if (isFlag || kept < 3) { if (!isFlag) kept++; continue; }
            w3.debugKill(e);
        }
        Asserts.eq("保留 全部旗舰 + 3 只普通蜂",
                w3.aliveCount(), Tuning.BASE_FLAGSHIPS + 3);

        w3.drainEvents();
        boolean sawFlagDive = false;
        for (int i = 0; i < 60 * 60 && !sawFlagDive; i++) {
            w3.step(1.0 / 60, Input.none());
            for (GameEvent ev : w3.drainEvents()) {
                if (ev == GameEvent.FLAGSHIP_DIVE) sawFlagDive = true;
            }
        }
        Asserts.that("旗舰俯冲登记 FLAGSHIP_DIVE", sawFlagDive, "60s 内未收到");
    }

    private record Outcome(int wave, int score, int alive) {}

    /**
     * 简单自动机：始终瞄准最近敌人并开火。
     *
     * <p>它不是「玩得好」，只是「能持续清场」，用来验证整轮可跑通且确定性成立。
     */
    private static Outcome autoPlay(long seed) {
        World w = new World(seed);
        w.startGame();
        w.debugSetLives(99);      // 排除死亡重开干扰，专测波次循环本身

        int steps = 60 * 240;   // 最多模拟 240 秒
        for (int i = 0; i < steps; i++) {
            Enemy target = formationTarget(w);
            boolean left = false, right = false;
            if (target != null) {
                double dx = target.x - w.player().x;
                if (dx < -2) left = true;
                else if (dx > 2) right = true;
            }
            boolean fire = true;
            w.step(1.0 / 60, Input.of(left, right, fire));

            if (w.wave() >= 2) break;
            if (w.state() == GameState.GAME_OVER) break;
        }
        return new Outcome(w.wave(), w.score(), w.aliveCount());
    }

    /**
     * 优先打编队里静止的目标：可预测、命中率高。
     * 俯冲中的敌人位置一直在变，用它做瞄准会让自动机基本打不中，
     * 测出来的"推不动波次"是瞄准策略的问题，不是游戏逻辑的问题。
     */
    private static Enemy formationTarget(World w) {
        Enemy best = null;
        double bestDx = Double.MAX_VALUE;
        for (Enemy e : w.enemies()) {
            if (!e.isAlive() || e.state != EnemyState.FORMATION) continue;
            double dx = Math.abs(e.x - w.player().x);
            if (dx < bestDx) { bestDx = dx; best = e; }
        }
        // 编队清空后（残局）再退化为打任意活着的
        return best != null ? best : nearestAlive(w);
    }

    private static Enemy nearestAlive(World w) {
        Enemy best = null;
        double bestD = Double.MAX_VALUE;
        for (Enemy e : w.enemies()) {
            if (!e.isAlive()) continue;
            double d = Math.abs(e.x - w.player().x) + Math.abs(e.y - w.player().y) * 0.2;
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    private static Enemy findByType(World w, EnemyType t) {
        for (Enemy e : w.enemies()) {
            if (e.isAlive() && e.type == t) return e;
        }
        return null;
    }

    // ---------- A43 ----------

    /**
     * 翻跟头必须「每段俯冲抽一次签」，而不是每帧重新掷骰子。
     *
     * <p><b>这条测试守的是什么 bug</b>：起翻判定一度写成 {@code rand.next() < LOOP_CHANCE}
     * 嵌在每帧都执行的 DIVING 分支里。蜜蜂要在起翻带内待十几帧，30% 于是被累积成
     * 「必然翻」——实测 150 段强制俯冲里 150 次起翻（100%），玩家看到的是每只蜜蜂
     * 都在转圈，{@code LOOP_CHANCE} 这个常量等于不存在。抽签挪到起飞时刻后，
     * 比例才真正等于概率；这里同时钉住「不是每只都翻」和「越到后面越多」。
     */
    private static void a43_loopRolledOncePerDive() {
        section("A43 翻跟头每段俯冲抽一次签");
        double w1 = loopRate(1);
        double w5 = loopRate(5);
        Asserts.that("第 1 波不是每只都翻", w1 > 0.15 && w1 < 0.50, "rate=" + w1);
        Asserts.that("第 5 波不是每只都翻", w5 > 0.40 && w5 < 0.85, "rate=" + w5);
        Asserts.that("翻跟头比例随波次上升", w5 > w1 + 0.15,
                "w1=" + w1 + " w5=" + w5);
    }

    /** 强制起飞 {@code n} 只蓝蜂，统计其中抽中「要翻跟头」的比例。 */
    private static double loopRate(int wave) {
        int n = 240;
        int flips = 0;
        for (int i = 0; i < n; i++) {
            World w = new World(1000L + i * 7919L);
            w.startGame();
            w.debugSetWave(wave);
            w.debugRestartWave(2);
            // 让调度器在下一次 update 时拿到新波次
            w.step(1.0 / 60, Input.none());
            Enemy e = findByType(w, EnemyType.BLUE);
            if (e == null) continue;
            w.debugStartDive(e);
            if (e.loopPlanned) flips++;
        }
        return flips / (double) n;
    }

    // ---------- A18 ----------

    /**
     * 俯冲不得在水平方向「冲过去又退回来」。
     *
     * <p><b>这条测试守的是什么 bug</b>：俯冲水平位移 = 正弦摆动 + 朝玩家收拢。
     * 靠近玩家后收拢项变小，若摆动仍是满幅，其反向半周会把敌人<b>推离</b>玩家，
     * 画面上表现为「俯冲到一半退回去又重新冲」，玩家会读成卡顿或犹豫。
     *
     * <p>实测修复前：靠近玩家后最大倒退 6px、水平反转 3 次；
     * 修复方式见 {@link Tuning#SWAY_HOME_RATIO}。
     *
     * <p>判据用「与玩家的水平距离是否变大」而不是「x 方向是否反转」——
     * 蛇形摆动本身允许 x 往返，只要净效果是在逼近玩家即可。
     */
    private static void a18_diveNoBacktrack() {
        section("A18 俯冲不倒退（附加）");

        int backFrames = 0;
        double worst = 0;

        // 多种子 × 多玩家位置，覆盖不同初始水平距离
        for (long seed : new long[]{1L, 7L, 42L, 99L, 2024L}) {
            for (double px : new double[]{20, 60, 112, 160, 205}) {
                World w = freshWorld();
                w.debugMovePlayerTo(px);
                Enemy e = findByType(w, EnemyType.BLUE);
                if (e == null) continue;
                w.debugStartDive(e);

                double prevDist = Math.abs(px - e.x);
                for (int i = 0; i < 60 * 6; i++) {
                    w.step(1.0 / 60, Input.none());
                    if (e.state != EnemyState.DIVING) break;
                    // 离队弧（前 48 帧）按原版是刻意向外甩的，本就不该拿「持续逼近」
                    // 来度量；这里只让 prevDist 跟上，判定从弧走完的第一帧开始。
                    if (e.arcFrame < Tuning.ARC_DX.length) {
                        prevDist = Math.abs(px - e.x);
                        continue;
                    }
                    // 翻跟头是刻意的圆周动作：水平先外扩、再收回，绕完一圈回到
                    // 起翻原点，净位移为 0，不属于本条要防的「冲过去又退回来」。
                    // 跳过回环帧，并把 prevDist 跟上，免得把整段圆弧当成一次倒退。
                    if (e.loopAngle > 0) {
                        prevDist = Math.abs(px - e.x);
                        continue;
                    }
                    double dist = Math.abs(px - e.x);
                    if (dist > prevDist + 0.05) {
                        backFrames++;
                        worst = Math.max(worst, dist - prevDist);
                    }
                    prevDist = dist;
                }
            }
        }

        Asserts.eq("俯冲中倒退帧数", backFrames, 0);
        Asserts.atMost("单帧最大倒退距离", worst, 0.05);
    }

    // ---------- A19 ----------

    /**
     * 每只蜜蜂的俯冲摆动风格必须随机分布，不能整队一个样。
     *
     * <p><b>为什么需要这条</b>：只有 {@code divePhase} 随机时，全队俯冲轨迹是
     * 同一族曲线的相位平移——幅度完全一样，看着整齐划一。加 {@link Enemy#swayScale}
     * 后必须验证它<b>真的</b>分散开，否则等于加了个恒等值。
     *
     * <p>判据：46 只里最高与最低的非旗舰风格相差要足够大（说明既有直冲又有绕弧），
     * 且取值不越界。
     */
    private static void a19_diveSwayVaries() {
        section("A19 俯冲摆动风格随机（附加）");

        World w = freshWorld();
        double min = Double.MAX_VALUE, max = -Double.MAX_VALUE;
        int distinctish = 0;
        int outOfRange = 0;
        double prev = -1;

        for (Enemy e : w.enemies()) {
            if (!e.isAlive()) continue;
            double s = e.swayScale;
            min = Math.min(min, s);
            max = Math.max(max, s);
            // 相邻两只差异超过 0.05 记为"明显不同"，用来看是否成片重复
            if (prev >= 0 && Math.abs(s - prev) > 0.05) distinctish++;
            prev = s;
            if (s < Tuning.SWAY_SCALE_MIN - 1e-9 || s > Tuning.SWAY_SCALE_MAX + 1e-9) {
                outOfRange++;
            }
        }

        Asserts.eq("风格越界个数", outOfRange, 0);
        Asserts.atLeast("最高与最低风格差异", max - min, 0.5);
        Asserts.atLeast("相邻明显不同的对数", distinctish, 20);

        // 同种子必须可复现（确定性是需求 A16 的前提）
        World w2 = freshWorld();
        double first = w.enemies().get(0).swayScale;
        double first2 = w2.enemies().get(0).swayScale;
        Asserts.eq("同种子风格可复现", (long) (first * 1e6), (long) (first2 * 1e6));
    }

    // ---------- A20：玩家被炸毁的视觉效果必须重于敌人 ----------

    private static void a20_playerExplosion() {
        section("A20 大炮被炸毁的爆炸（附加）");
        World w = freshWorld();
        w.startGame();
        run(w, 1.0, Input.none());

        // 敌人爆炸的基线：打掉一只普通蜂，数粒子
        Enemy target = findByType(w, EnemyType.BLUE);
        w.debugKill(target);
        int enemyCount = w.effects().size();
        int enemyMaxSize = 0;
        double enemyMaxLife = 0;
        for (Effect e : w.effects()) {
            enemyMaxSize = Math.max(enemyMaxSize, e.size);
            enemyMaxLife = Math.max(enemyMaxLife, e.maxLife);
        }

        // 玩家爆炸
        World w2 = freshWorld();
        w2.startGame();
        run(w2, 1.0, Input.none());
        w2.drainEvents();        // 先清掉开局旋律等历史事件，下面只认阵亡这一条
        w2.debugKillPlayer();
        int playerCount = w2.effects().size();
        int playerMaxSize = 0;
        double playerMaxLife = 0;
        for (Effect e : w2.effects()) {
            playerMaxSize = Math.max(playerMaxSize, e.size);
            playerMaxLife = Math.max(playerMaxLife, e.maxLife);
        }

        System.out.println("    敌人爆炸: " + enemyCount + " 粒子, 最大 " + enemyMaxSize
                + "px, 寿命 " + enemyMaxLife + "s");
        System.out.println("    玩家爆炸: " + playerCount + " 粒子, 最大 " + playerMaxSize
                + "px, 寿命 " + playerMaxLife + "s");

        Asserts.that("玩家爆炸粒子数明显更多", playerCount >= enemyCount * 2,
                playerCount + " vs " + enemyCount);
        Asserts.that("玩家爆炸碎片更大", playerMaxSize > enemyMaxSize,
                playerMaxSize + "px vs " + enemyMaxSize + "px");
        Asserts.that("玩家爆炸持续更久", playerMaxLife >= enemyMaxLife * 1.5,
                playerMaxLife + "s vs " + enemyMaxLife + "s");
        // 原断言写死 true，等于什么都没测；这里真去事件队列里找
        boolean sawPlayerDie = false;
        for (GameEvent ev : w2.drainEvents()) {
            if (ev == GameEvent.PLAYER_DIE) sawPlayerDie = true;
        }
        Asserts.that("玩家阵亡登记了 PLAYER_DIE", sawPlayerDie, "未收到事件");
    }

    // ---------- A21：背景低音节拍 ----------

    /**
     * 背景低音节拍：必须存在、间隔随波次缩短、且暂停时不走。
     *
     * <p><b>为什么这三条都要测</b>：
     * <ul>
     *   <li>只测"有节拍"——看不到它是否随波次加速，慢吞吞地响也能过；</li>
     *   <li>只测"加速"——不测暂停，会让暂停期间每帧仍在攒节拍事件，
     *       恢复时一次喷出几十声（用户会听到"卡碟"）；</li>
     *   <li>暂停即"逻辑时间不前进"是需求 A15 的一部分，节拍也不例外。</li>
     * </ul>
     */
    private static void a21_bassPulse() {
        section("A21 背景低音节拍（附加）");

        // 1) 游玩中确实有节拍
        World w = freshWorld();
        w.startGame();
        w.drainEvents();
        int pulses = 0;
        for (int i = 0; i < 60 * 6; i++) {
            w.step(1.0 / 60, Input.none());
            for (GameEvent ev : w.drainEvents()) {
                if (ev == GameEvent.BASS_PULSE) pulses++;
            }
        }
        Asserts.atLeast("6 秒内有节拍", pulses, 4);
        System.out.println("    6 秒节拍数 = " + pulses);

        // 2) 波次越高间隔越短
        double i1 = Tuning.bassInterval(1);
        double i10 = Tuning.bassInterval(10);
        double i20 = Tuning.bassInterval(20);
        Asserts.that("节拍随波次加快", i1 > i10 && i10 >= i20,
                i1 + " > " + i10 + " >= " + i20);
        Asserts.that("间隔有下限", i20 >= Tuning.BASS_INTERVAL_MIN - 1e-9,
                "i20=" + i20 + " min=" + Tuning.BASS_INTERVAL_MIN);

        // 3) 暂停期间不产生节拍
        World w2 = freshWorld();
        w2.startGame();
        run(w2, 0.5, Input.none());
        w2.togglePause();
        w2.drainEvents();
        run(w2, 3.0, Input.none());
        int pausedPulses = 0;
        for (GameEvent ev : w2.drainEvents()) {
            if (ev == GameEvent.BASS_PULSE) pausedPulses++;
        }
        Asserts.eq("暂停期间没有节拍", pausedPulses, 0);
    }

    // ---------- A22：入场飞入 ----------

    /**
     * 入场飞入：编队从槽位上方汇入，并在 {@code ENTRANCE_TIME} 后精确归零。
     *
     * <p><b>为什么必须断言"归零"而不是"变小"</b>：入场偏移是叠加在所有
     * FORMATION 敌人上的。如果它无论如何都留哪怕 0.01px 的残值，那么
     * 「敌人在槽位上」这个前提在全局就永久不成立——所有依赖槽位坐标的
     * 判断（自动瞄准、命中、归位）都会带上一个说不清来源的系统偏差。
     * 所以这里要的是「到点后严格为 0」。
     */
    private static void a22_entranceFlyIn() {
        section("A22 编队入场飞入（附加）");

        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.BLUE);
        Slot s = w.formation().get(e.slotIndex);

        // 开局瞬间：偏移为负；推进一帧后敌人真的被画到槽位上方
        // （startGame 只建好编队，位置要等第一次 updateEnemies 才叠加偏移）
        Asserts.that("开局时编队在上方", w.entranceOffset() < 0,
                "offset=" + w.entranceOffset());
        w.step(1.0 / 60, Input.none());
        double y0 = e.y;
        Asserts.that("敌人初始位置高于槽位", y0 < s.y,
                "y=" + y0 + " slotY=" + s.y);

        // 推进到入场结束之后
        run(w, Tuning.ENTRANCE_TIME + 0.5, Input.none());
        Asserts.eq("入场偏移归零", w.entranceOffset(), 0.0, 1e-12);

        // 归零后敌人应回到槽位附近（只剩 ±1.2px 悬停浮动 + 摆动只作用于 x）
        // 侧翼出击（#2）会优先抽走最边上那几只，这里换一只<b>仍在编队</b>的样本，
        // 否则测的是俯冲坐标而不是「归位」——那正是这条断言要排除的情况。
        Enemy resting = null;
        for (Enemy x : w.enemies()) {
            if (x.isAlive() && x.state == EnemyState.FORMATION && x.type == EnemyType.BLUE) {
                resting = x;
                break;
            }
        }
        Asserts.that("仍有蜜蜂留在编队里", resting != null, "no FORMATION BLUE");
        Slot s2 = w.formation().get(resting.slotIndex);
        Asserts.eq("归位后 y 回到槽位", resting.y, s2.y, 2.0);

        // 入场过程中不应该有敌人开出屏幕下方的"越界"位置
        Asserts.that("入场偏移不会把编队推到屏幕下方", y0 < Tuning.WORLD_H,
                "y0=" + y0);
    }

    // ---------- A23：俯冲姿态（附加） ----------

    /**
     * 俯冲时敌人必须"朝着行进方向"倾斜，否则玩家看不出它往哪拐。
     *
     * <p>倾斜由 model 层的 {@link Enemy#vx} 驱动，渲染层只读它，
     * 所以这条断言在 model 层就能验证——不需要像素比对。
     */
    private static void a23_diveLean() {
        section("A23 俯冲倾斜姿态（附加）");

        World w = freshWorld();
        run(w, 1.5, Input.none());   // 等入场结束
        Enemy e = findByType(w, EnemyType.BLUE);
        w.debugStartDive(e);

        // 跑一段，采集俯冲过程中的水平速度极值
        run(w, 2.0, Input.none());
        boolean sawLeft = false, sawRight = false;
        double maxAbs = 0;
        for (Enemy x : w.enemies()) {
            if (!x.isAlive()) continue;
            if (x.vx > 8) sawRight = true;
            if (x.vx < -8) sawLeft = true;
            maxAbs = Math.max(maxAbs, Math.abs(x.vx));
        }
        Asserts.that("俯冲中出现显著横向速度", sawLeft || sawRight,
                "maxAbs=" + maxAbs);
        Asserts.that("横向速度在合理范围（不会瞬移）", maxAbs < 400,
                "maxAbs=" + maxAbs);

        // 编队中的敌人不应带横向速度（否则会一直倾斜抖动）
        World w2 = freshWorld();
        run(w2, 2.0, Input.none());
        boolean formationStill = true;
        for (Enemy x : w2.enemies()) {
            if (x.isAlive() && x.state == EnemyState.FORMATION && Math.abs(x.vx) > 1e-9) {
                formationStill = false;
                break;
            }
        }
        Asserts.that("编队中横向速度为零", formationStill, "有敌人残留 vx");
    }

    // ---------- A24：兵种俯冲差异（对齐原版） ----------

    /**
     * 原版三种蜜蜂的俯冲手感不同：蓝蜂最慢且大范围扫掠，紫蜂更快更直，
     * 红蜂与蓝蜂同速。此前本作所有兵种用同一个 {@code DIVE_BASE_SPEED}，
     * 玩家只能靠颜色分辨，这一条守住「能靠轨迹预判」。
     *
     * <p>纵向速度只由 {@code DIVE_BASE_SPEED + PER_WAVE*wave} 乘以兵种倍率决定，
     * 与摆动无关，所以可以单帧差分精确测出。
     */
    private static void a24_typeDiveDifferences() {
        section("A24 兵种俯冲速度/轨迹差异（对齐原版）");

        Asserts.that("紫蜂比蓝蜂快",
                EnemyType.PURPLE.diveSpeedMul() > EnemyType.BLUE.diveSpeedMul(),
                "紫倍率=" + EnemyType.PURPLE.diveSpeedMul()
                        + " 蓝倍率=" + EnemyType.BLUE.diveSpeedMul());
        Asserts.eq("红蜂与蓝蜂同速",
                (long) (EnemyType.RED.diveSpeedMul() * 1000),
                (long) (EnemyType.BLUE.diveSpeedMul() * 1000));
        Asserts.that("蓝蜂摆幅大于紫蜂（蓝大扫掠、紫更直）",
                EnemyType.BLUE.swayStyle() > EnemyType.PURPLE.swayStyle(),
                "蓝=" + EnemyType.BLUE.swayStyle() + " 紫=" + EnemyType.PURPLE.swayStyle());

        // 实测一帧纵向位移，换算成 px/s
        double blueVy = measureDiveVy(EnemyType.BLUE);
        double purpleVy = measureDiveVy(EnemyType.PURPLE);
        double redVy = measureDiveVy(EnemyType.RED);

        Asserts.atLeast("实测紫蜂纵向速度更快（≥10%）", purpleVy - blueVy, blueVy * 0.10);
        Asserts.eq("实测红蜂纵向速度≈蓝蜂", redVy, blueVy, 2.0);
    }

    /** 让指定兵种单独俯冲一帧，返回纵向速度 px/s。 */
    private static double measureDiveVy(EnemyType type) {
        World w = freshWorld();
        run(w, 1.5, Input.none());          // 等入场结束
        Enemy e = findByType(w, type);
        w.debugStartDive(e);
        double y0 = e.y;
        w.step(1.0 / 60, Input.none());
        return (e.y - y0) * 60.0;
    }

    // ---------- A25：护卫贴身（对齐原版） ----------

    /**
     * 原版描绘护卫「全程紧贴旗舰」——三机成一小队压下来。
     *
     * <p>此前护卫只是<b>同时起飞</b>，之后各自按随机摆动飞散，几秒后就散成一团，
     * 既没有压迫感，玩家也分辨不出"谁在护航"。这条断言锁住相对偏移不变。
     */
    private static void a25_escortTightProximity() {
        section("A25 护卫贴身跟随旗舰（对齐原版）");

        World w = freshWorld();
        run(w, 1.5, Input.none());
        Enemy flag = findByType(w, EnemyType.FLAGSHIP);
        w.debugStartDive(flag);

        int escorts = 0;
        for (Enemy o : w.enemies()) {
            if (o.escortOwner == flag) escorts++;
        }
        Asserts.atLeast("旗舰带护卫俯冲", escorts, 1);

        // 飞 1.2 秒（此间旗舰仍在屏幕内），相对偏移必须保持不变
        run(w, 1.2, Input.none());

        double maxErr = 0;
        int alive = 0;
        for (Enemy o : w.enemies()) {
            if (o.escortOwner == flag && o.isAlive()
                    && o.state == EnemyState.DIVING) {
                alive++;
                maxErr = Math.max(maxErr, Math.abs((o.x - flag.x) - o.escortOffset));
                maxErr = Math.max(maxErr, Math.abs((o.y - flag.y) - o.escortOffsetY));
            }
        }
        Asserts.atLeast("仍有护卫在飞", alive, 1);
        Asserts.eq("护卫相对偏移全程不变（贴身）", maxErr, 0.0, 0.01);
    }

    // ---------- A30 ----------

    /**
     * 离队弧必须照原版 $1E00 表走：先向外甩出去，再收回来。
     *
     * <p><b>守什么</b>：弧若被"参数化逼近"简化成直线或对称弧，画面上也在动，
     * 但原版的辨识度恰在这段不对称的「拐出去再扑回来」。所以按表核对累计位移，
     * 而不是只检查"有没有横向移动"。
     */
    private static void a30_arcBreakoff() {
        section("A30 离队弧对齐 $1E00 表");

        Asserts.eq("弧表长度（帧）", Tuning.ARC_DX.length, 48);
        int[] cum = new int[Tuning.ARC_DX.length];
        int run = 0;
        for (int i = 0; i < cum.length; i++) {
            run += Tuning.ARC_DX[i];
            cum[i] = run;
        }
        Asserts.eq("累计位移@第8帧", cum[7], -8);
        Asserts.eq("累计位移@第16帧", cum[15], -13);
        Asserts.eq("累计位移@第24帧（最外）", cum[23], -16);
        Asserts.eq("累计位移@第32帧", cum[31], -14);
        Asserts.eq("累计位移@第40帧", cum[39], -10);
        Asserts.eq("累计位移@第48帧（收回）", cum[47], -2);

        World w = freshWorld();
        w.debugMovePlayerTo(200);          // 玩家在右侧：弧向左甩＝与追尾方向相反
        Enemy e = null;
        for (Enemy o : w.enemies()) {
            if (o.type == EnemyType.BLUE && o.isAlive() && o.x > 40) { e = o; break; }
        }
        Asserts.that("找到右侧蓝蜂样本", e != null, "没有合适样本");
        if (e == null) return;
        w.debugStartDive(e);

        double x0 = e.x;
        int frames = 0;
        for (int i = 0; i < 24; i++) {
            int before = e.arcFrame;
            w.step(1.0 / 60, Input.none());
            if (e.arcFrame > before) frames++;
        }
        Asserts.eq("前 24 帧都在弧里", frames, 24);
        Asserts.eq("第 24 帧累计外甩", x0 - e.x, 16.0, 0.01);

        for (int i = 0; i < 24; i++) {
            int before = e.arcFrame;
            w.step(1.0 / 60, Input.none());
            if (e.arcFrame > before) frames++;
        }
        Asserts.eq("弧共 48 帧", frames, 48);
        Asserts.eq("弧结束时净位移", x0 - e.x, 2.0, 0.01);

        // 弧走完后必须恢复追尾：玩家在右侧，x 应当开始回升
        Asserts.that("弧后仍在俯冲", e.state == EnemyState.DIVING, e.state.name());
        double xAtArcEnd = e.x;
        for (int i = 0; i < 20; i++) w.step(1.0 / 60, Input.none());
        Asserts.that("弧后恢复追尾（向右收拢）", e.x > xAtArcEnd + 1.0, "x=" + e.x);
    }

    // ---------- A31 ----------

    /**
     * A③：活着飞完一次俯冲 → {@code sortieCount} +1，飞得越久追尾越贴脸。
     *
     * <p><b>守什么</b>：这计数器是「同一架越打越难缠」的唯一依据。若只在字段里
     * 声明、从不累加（曾经的 bug），{@code veteranPullMul} 永远返回 1.0，
     * 整套机制静默失效——功能看起来「写完了」，实际一行都没生效。
     * 所以这里断言<b>真实俯冲→归队</b>两轮后计数确实涨到 2。
     */
    private static void a31_sortieAccumulates() {
        section("A31 老手俯冲计数（A③）");
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.PURPLE);
        Asserts.that("找到紫蜂样本", e != null, "null");
        if (e == null) return;
        Asserts.eq("初始 sortieCount", e.sortieCount, 0);

        for (int round = 1; round <= 2; round++) {
            w.debugStartDive(e);
            e.y = Tuning.WORLD_H + 50;              // 飞出屏幕 → RETURNING
            w.step(1.0 / 60, Input.none());
            run(w, 8.0, Input.none());              // 飞回槽位
            Asserts.eq("第 " + round + " 次归队后计数", e.sortieCount, round);
            Asserts.that("已回到编队", e.state == EnemyState.FORMATION, e.state.name());
        }
    }

    // ---------- A32 ----------

    /**
     * C⑥：自适应难度按「近期掉命」调节俯冲间隔。
     *
     * <p><b>守什么</b>：三件事——①没掉命时收紧（间隔更短）；
     * ②挨打越多间隔越长（乘性放宽，单调）；
     * ③超出统计窗口后自动遗忘（否则「曾经死过」会永久降压，练熟也回不来）。
     */
    private static void a32_adaptiveDifficulty() {
        section("A32 自适应难度（C⑥）");
        DiveScheduler s = new DiveScheduler(new Rand(7));

        // ① 稳定表现 → 收紧
        Asserts.eq("无掉命时收紧倍率", s.gapMultiplier(), Tuning.ADAPT_CLEAN_MUL, 1e-9);

        // ② 每次掉命都放宽，且单调不减
        s.notePlayerDeath();
        double m1 = s.gapMultiplier();
        s.notePlayerDeath();
        double m2 = s.gapMultiplier();
        Asserts.that("掉 1 次后比稳定时更宽", m1 > Tuning.ADAPT_CLEAN_MUL, "m1=" + m1);
        Asserts.that("掉 2 次比掉 1 次更宽", m2 > m1, "m1=" + m1 + " m2=" + m2);

        // 大量掉命 → 封顶，不会无限拉长
        for (int i = 0; i < 50; i++) s.notePlayerDeath();
        Asserts.eq("放宽倍率封顶", s.gapMultiplier(), Tuning.ADAPT_GAP_MAX_MUL, 1e-9);

        // ③ 推进时间超过统计窗口 → 旧账清零，回到稳定收紧
        DiveScheduler s2 = new DiveScheduler(new Rand(9));
        s2.notePlayerDeath();
        Asserts.that("掉命后先放宽", s2.gapMultiplier() > Tuning.ADAPT_CLEAN_MUL,
                "mul=" + s2.gapMultiplier());
        // update 内部推进 clock；用空敌群即可（只剩计时推进）
        s2.update(Tuning.ADAPT_WINDOW_SEC + 1.0, new ArrayList<Enemy>(), 46);
        Asserts.eq("窗口过期后遗忘旧掉命", s2.gapMultiplier(), Tuning.ADAPT_CLEAN_MUL, 1e-9);
    }

    // ---------- A33 ----------

    /**
     * A①：只有横向对准玩家才开火。
     *
     * <p><b>守什么</b>：原版 {@code $0E54-$0E63} 是「下降到玩家那条竖线才发射」，
     * 而不是任意时刻随机计时。若退化成计时器，子弹会在远离玩家的位置喷出，
     * 看起来像在原地下雨，玩家侧移毫无意义。这里把一只蜜蜂摆到横向偏离
     * 向量外，断言它不出弹；再挪到玩家正上方，断言立刻出弹。
     */
    private static void a33_aimGatedFire() {
        section("A33 瞄准才开火（A①）");
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.PURPLE);
        Asserts.that("找到样本", e != null, "null");
        if (e == null) return;

        w.debugStartDive(e);
        double bandY = (Tuning.ENEMY_FIRE_Y_NEAR + Tuning.ENEMY_FIRE_Y_LIMIT) / 2.0;
        e.y = bandY;
        e.arcFrame = Tuning.ARC_DX.length;   // 跳过离队弧，直接进追尾段，便于控位
        e.fireTimer = 0;                     // 计时已到，只等「对准」这一个条件

        // 未对准：横向偏离远超容差（容差最大 ~20px，这里偏 80px）
        e.x = w.player().x + 80;
        int before = w.enemyBullets().size();
        w.step(1.0 / 60, Input.none());
        Asserts.eq("未对准不出弹", w.enemyBullets().size(), before);

        // 对准：横坐标压到玩家正上方
        e.x = w.player().x;
        e.y = bandY;
        e.fireTimer = 0;
        w.step(1.0 / 60, Input.none());
        Asserts.that("对准后出弹", w.enemyBullets().size() > before,
                "before=" + before + " after=" + w.enemyBullets().size());

        // 起飞该清掉首发冷却。
        //
        // 这是实测抓出来的回归点：冷却只在俯冲中递减，而初值 0.9~1.6s 比「起飞
        // 到进入可开火带」还长，于是「对准的帧」永远撞不上「计时走完」，60 秒
        // 只开火 0~2 发，瞄准门等于把开火整个关掉。清掉后首发只由对准决定。
        World w2 = freshWorld();
        Enemy e2 = findByType(w2, EnemyType.PURPLE);
        if (e2 != null) {
            e2.fireTimer = 99;   // 先塞一个很大的冷却，验证起飞会覆盖它
            w2.debugStartDive(e2);
            Asserts.eq("起飞后首发冷却清零", e2.fireTimer, 0.0, 1e-9);
        }

        // 容差的下限不能再收紧到「必中才开火」。
        //
        // 曾经取 6px（= 玩家命中半宽 5 + 弹半宽 1，保证每发必中），结果俯冲的
        // 横向收敛比想象慢：进带时平均还差 41px 以上，整段俯冲只有 3%~15% 能
        // 进 6px（probe/AimProbe 实测）。这里钉住「容差内偏一点也能开火」和
        // 「明显偏出仍然不开火」两侧，谁把常量调回 6，这条就会红。
        World w3 = freshWorld();
        Enemy e3 = findByType(w3, EnemyType.PURPLE);
        if (e3 != null) {
            w3.debugStartDive(e3);
            e3.y = bandY;
            e3.arcFrame = Tuning.ARC_DX.length;
            e3.fireTimer = 0;
            e3.x = w3.player().x + Tuning.AIM_TOLERANCE_BASE - 1;
            int b3 = w3.enemyBullets().size();
            w3.step(1.0 / 60, Input.none());
            Asserts.that("容差边缘仍开火（容差没被收成必中）",
                    w3.enemyBullets().size() > b3,
                    "偏 " + (Tuning.AIM_TOLERANCE_BASE - 1) + "px 未开火");

            e3.x = w3.player().x + Tuning.AIM_TOLERANCE_BASE + 20;
            e3.y = bandY;
            e3.fireTimer = 0;
            int b4 = w3.enemyBullets().size();
            w3.step(1.0 / 60, Input.none());
            Asserts.eq("偏出容差 20px 仍不开火", w3.enemyBullets().size(), b4);
        }
    }

    // ---------- A34 ----------

    /**
     * B④：交叉包夹 —— 两只同时在玩家<b>两侧</b>起飞。
     *
     * <p><b>守什么</b>：包夹的意义全在「一左一右」，若补偿那只也在同一侧，
     * 就只是普通地多放一只，夹不住走位。这里让调度器自然起飞，采样到两只
     * 同时起飞的那一轮，断言两者分居玩家两侧。
     */
    private static void a34_pincerTwoSides() {
        section("A34 交叉包夹两侧（B④）");
        boolean sawPincer = false;
        boolean opposite = true;
        String detail = "400 个种子内未出现两只同时起飞";
        for (int seed = 1; seed <= 400 && !sawPincer; seed++) {
            // 20 只活着 → 同屏上限 2，正好留出包夹名额（diving+1 < cap）
            List<Enemy> enemies = new ArrayList<Enemy>();
            for (int i = 0; i < 20; i++) {
                double x = (i % 2 == 0) ? 60 + i * 3 : Tuning.WORLD_W - 60 - i * 3;
                enemies.add(new Enemy(EnemyType.PURPLE, i, x, 80,
                        0.0, 0.0, 2.0, 1.0));
            }
            DiveScheduler s = new DiveScheduler(new Rand(seed));
            s.reset(0.0);                       // 第一次 update 即可发起
            s.setPlayerX(Tuning.WORLD_W / 2.0);
            List<Enemy> started = s.update(1.0, enemies, 20);
            if (started.size() == 2) {
                sawPincer = true;
                Enemy a = started.get(0), b = started.get(1);
                boolean aLeft = a.x < Tuning.WORLD_W / 2.0;
                boolean bLeft = b.x < Tuning.WORLD_W / 2.0;
                opposite = aLeft != bLeft;
                detail = "seed=" + seed + " a.x=" + a.x + " b.x=" + b.x;
            }
        }
        Asserts.that("采样到交叉包夹", sawPincer, detail);
        Asserts.that("包夹两只分居玩家两侧", opposite, detail + "（同侧，夹不住）");
    }

    // ---------- A35 ----------

    /**
     * A②：低空加速扑击 —— 纵向越过 {@link Tuning#DIVE_RUSH_Y} 后步进乘一档。
     *
     * <p><b>守什么</b>：原版 {@code $0E6B-$0E74} 在接近玩家水平面时把纵向步进从
     * 1px 提到 1~2px/帧，这是「最后扑脸」的紧张感来源。本作若丢了这一档，
     * 蜜蜂就像贴着尺子匀速滑下来，玩家侧移一步就躲开。
     *
     * <p>量的是<b>同一只蜜蜂</b>在线上下各走一帧的纵向位移比：其它系数
     * （波次速度、兵种倍率、dt）两次完全相同，所以比值必须精确等于
     * {@link Tuning#DIVE_RUSH_MUL}。
     */
    private static void a35_lowAltitudeRush() {
        section("A35 低空加速扑击（A②）");
        World w = freshWorld();
        Enemy e = findByType(w, EnemyType.PURPLE);
        Asserts.that("找到样本", e != null, "null");
        if (e == null) return;

        w.debugStartDive(e);
        e.arcFrame = Tuning.ARC_DX.length;   // 跳过离队弧，只量追尾段的纵向
        e.fireTimer = 99;                    // 排除开火改变状态的可能
        double dt = 1.0 / 60;

        e.y = Tuning.DIVE_RUSH_Y - 4;        // 还没过线
        double highStart = e.y;
        w.step(dt, Input.none());
        double highStep = e.y - highStart;

        e.y = Tuning.DIVE_RUSH_Y + 4;        // 已经过线
        double lowStart = e.y;
        w.step(dt, Input.none());
        double lowStep = e.y - lowStart;

        Asserts.that("高空也有纵向位移", highStep > 0, "" + highStep);
        // 先要求「确实更快」这个行为本身，再校准到常量。
        // 只写 ratio == DIVE_RUSH_MUL 是自指的：把常量改成 1.0 它照样绿，
        // 等于没测「扑击存不存在」（已用变异测试确认）。
        Asserts.that("过线后纵向明显加速（扑击真实存在）",
                lowStep > highStep * 1.2,
                "过线前 " + highStep + " / 过线后 " + lowStep);
        Asserts.eq("过线后步进 = 过线前 × 加速倍数",
                lowStep / highStep, Tuning.DIVE_RUSH_MUL, 1e-6);
    }

    // ---------- A36 ----------

    /**
     * B⑤：按玩家速度做开火提前量。
     *
     * <p><b>守什么</b>：玩家横移时，瞄准点要往他前进的方向偏 {@code vx × AIM_LEAD_SEC}
     * （上限 {@code AIM_LEAD_MAX}）。否则子弹永远落在玩家「刚才」的位置，
     * 横移中的玩家几乎不可能被击中，提前量就是无害的装饰。
     *
     * <p>构造上让两种情形只差「玩家是否在动」：蜜蜂都放在容差外
     * {@code AIM_TOLERANCE_BASE + 4} px 处，静止时必然不开火；玩家按右移时
     * 瞄准点前移 5.4px，落回容差内才开火。容差本身由 A33 钉住，这里只测偏移。
     */
    private static void a36_aimLead() {
        section("A36 开火提前量（B⑤）");
        World w = freshWorld();
        w.debugMovePlayerTo(Tuning.WORLD_W / 2.0);
        double dt = 1.0 / 60;

        // 先按住右移一帧：内核用「实测位移 / dt」记横向速度，见 World#updatePlayer
        w.step(dt, Input.of(false, true, false));

        Enemy moving = findByType(w, EnemyType.PURPLE);
        Asserts.that("找到移动场景样本", moving != null, "null");
        if (moving == null) return;
        w.debugStartDive(moving);
        moving.arcFrame = Tuning.ARC_DX.length;
        moving.y = (Tuning.ENEMY_FIRE_Y_NEAR + Tuning.ENEMY_FIRE_Y_LIMIT) / 2.0;
        moving.fireTimer = 0;
        moving.x = w.player().x + Tuning.AIM_TOLERANCE_BASE + 4;
        int before = w.enemyBullets().size();
        w.step(dt, Input.of(false, true, false));
        Asserts.that("玩家右移时提前量把瞄准点拉过来 → 开火",
                w.enemyBullets().size() > before,
                "偏 " + (Tuning.AIM_TOLERANCE_BASE + 4) + "px 且玩家在移动，却没开火");

        // 松手一帧，横向速度归零；同样的几何关系改为必然不开火
        w.step(dt, Input.none());

        Enemy still = findByType(w, EnemyType.BLUE);
        Asserts.that("找到静止场景样本", still != null, "null");
        if (still == null) return;
        w.debugStartDive(still);
        still.arcFrame = Tuning.ARC_DX.length;
        still.y = (Tuning.ENEMY_FIRE_Y_NEAR + Tuning.ENEMY_FIRE_Y_LIMIT) / 2.0;
        still.fireTimer = 0;
        still.x = w.player().x + Tuning.AIM_TOLERANCE_BASE + 4;
        int before2 = w.enemyBullets().size();
        w.step(dt, Input.none());
        Asserts.eq("玩家静止时没有提前量 → 不开火", w.enemyBullets().size(), before2);
    }

    // ---------- A37-A40：D 批（原版编队出击机制） ----------

    /** 造一批只含指定类型的合成敌人，用于直接驱动 DiveScheduler。 */
    private static List<Enemy> syntheticRow(EnemyType type, int n, double leftX, double rightX) {
        List<Enemy> out = new ArrayList<Enemy>();
        for (int i = 0; i < n; i++) {
            double t = n == 1 ? 0 : (double) i / (n - 1);
            out.add(new Enemy(type, i, leftX + (rightX - leftX) * t, 80, 0.0, 0.0, 2.0, 1.0));
        }
        return out;
    }

    /**
     * #2 侧翼交替出击（原版 {@code $136F}/{@code $1426}）。
     *
     * <p><b>守什么</b>：每次出击必须来自编队最边上的那一只，且左右<b>交替</b>。
     * 若退回随机选人，起飞点会散在编队中部；若只挑一边，另一侧永远没人扑。
     */
    private static void a37_diveFlankAlternates() {
        section("A37 侧翼交替出击（#2）");
        List<Enemy> enemies = syntheticRow(EnemyType.PURPLE, 10, 40, Tuning.WORLD_W - 40);
        DiveScheduler s = new DiveScheduler(new Rand(7));
        s.setPlayerX(Tuning.WORLD_W / 2.0);
        s.setWave(1);

        double minX = 1e9, maxX = -1e9;
        for (Enemy e : enemies) { minX = Math.min(minX, e.x); maxX = Math.max(maxX, e.x); }

        // 逐次发起：reset(0) 只调用一次——reset 会同时重置「下一侧」标志，
        // 每轮都调等于每轮都从左翼开始，测不出交替。之后用大 dt 让出兵计时到点，
        // 并把上一轮起飞的人放回编队（模拟它们飞完归位），保证每次只观察一只。
        s.reset(0.0);
        double[] pickedX = new double[4];
        for (int i = 0; i < pickedX.length; i++) {
            List<Enemy> got = s.update(5.0, enemies, 20);
            pickedX[i] = got.isEmpty() ? Double.NaN : got.get(0).x;
            for (Enemy e : got) e.state = EnemyState.FORMATION;   // 让下一轮还能选
        }

        Asserts.that("第 1 次来自左翼", Math.abs(pickedX[0] - minX) < 0.5, "x=" + pickedX[0]);
        Asserts.that("第 2 次来自右翼", Math.abs(pickedX[1] - maxX) < 0.5, "x=" + pickedX[1]);
        Asserts.that("第 3 次回到左翼", Math.abs(pickedX[2] - minX) < 0.5, "x=" + pickedX[2]);
        Asserts.that("第 4 次回到右翼", Math.abs(pickedX[3] - maxX) < 0.5, "x=" + pickedX[3]);

        // 反向验证：把交替标志翻过去，第一次就该从右翼起（否则上面的断言测的是固定方向）
        DiveScheduler s2 = new DiveScheduler(new Rand(7));
        s2.setPlayerX(Tuning.WORLD_W / 2.0);
        s2.setWave(1);
        List<Enemy> fresh = syntheticRow(EnemyType.PURPLE, 10, 40, Tuning.WORLD_W - 40);
        s2.reset(0.0);
        List<Enemy> first = s2.update(1.0, fresh, 20);
        Asserts.that("首次出击朝左", Math.abs(first.get(0).x - 40) < 0.5, "x=" + first.get(0).x);
    }

    /**
     * #6 有旗舰在场时只派蓝/紫，旗舰全灭才轮到红蜂（原版 {@code $138A-$13BD}）。
     *
     * <p><b>守什么</b>：红蜂在旗舰存活时是护卫，不该自己单飞扑人。若放行，
     * 玩家会在旗舰还完好时被红蜂单独偷袭，且「护卫」这个身份失去意义。
     */
    private static void a38_flagshipGatesRedAliens() {
        section("A38 旗舰在场只派蓝紫（#6）");

        // 场景 A：有旗舰 → 红蜂一只都不该被选中（跑很多次，排除偶然）
        List<Enemy> withFlag = new ArrayList<Enemy>();
        withFlag.add(Enemy.flagship(0, Tuning.WORLD_W / 2.0, 20, 0, 0, 2, 1.0));
        withFlag.addAll(syntheticRow(EnemyType.RED, 4, 30, Tuning.WORLD_W - 30));
        withFlag.addAll(syntheticRow(EnemyType.PURPLE, 4, 30, Tuning.WORLD_W - 30));

        boolean redChosen = false;
        for (int seed = 1; seed <= 60; seed++) {
            DiveScheduler s = new DiveScheduler(new Rand(seed));
            s.setPlayerX(Tuning.WORLD_W / 2.0);
            s.setWave(1);
            s.reset(0.0);
            List<Enemy> got = s.update(1.0, withFlag, withFlag.size());
            for (Enemy e : got) {
                if (e.type == EnemyType.RED) redChosen = true;
                // 让被选中的回到编队，下一轮还能继续选
                e.state = EnemyState.FORMATION;
            }
        }
        Asserts.that("有旗舰时红蜂从不单独出击", !redChosen, "红蜂被选中");

        // 场景 B：没有旗舰 → 只剩红蜂时它们必须能出击（不是被一律禁掉）
        List<Enemy> noFlag = new ArrayList<Enemy>();
        noFlag.addAll(syntheticRow(EnemyType.RED, 4, 30, Tuning.WORLD_W - 30));
        boolean redAllowed = false;
        for (int seed = 1; seed <= 20 && !redAllowed; seed++) {
            DiveScheduler s = new DiveScheduler(new Rand(seed));
            s.setPlayerX(Tuning.WORLD_W / 2.0);
            s.setWave(1);
            s.reset(0.0);
            List<Enemy> got = s.update(1.0, noFlag, noFlag.size());
            for (Enemy e : got) {
                if (e.type == EnemyType.RED) redAllowed = true;
                e.state = EnemyState.FORMATION;
            }
        }
        Asserts.that("旗舰全灭后红蜂可以出击", redAllowed, "红蜂从未被选中");
    }

    /**
     * #7 同屏可出击数随波次放宽（原版 {@code $1352-$135E}）。
     *
     * <p><b>守什么</b>：不能只随存活数变。原版上限来自难度档 1~4，本作映射到
     * 波次；否则高波次满编和低波次满编永远一样松。
     */
    private static void a39_diveCapGrowsWithWave() {
        section("A39 出击上限随波次放宽（#7）");

        int w1 = DiveScheduler.diveCapFor(30, 1);
        int w10 = DiveScheduler.diveCapFor(30, 10);
        Asserts.that("高波次上限不低于低波次", w10 >= w1, "w1=" + w1 + " w10=" + w10);
        Asserts.that("波次确实放宽了上限", w10 > w1, "w1=" + w1 + " w10=" + w10);

        // 残局上限不因波次无限膨胀
        int late = DiveScheduler.diveCapFor(30, 99);
        Asserts.atMost("上限封顶", late, Tuning.DIVE_CAP_MAX);
        Asserts.atLeast("上限至少 1", DiveScheduler.diveCapFor(30, 1), 1);

        // 存活数少时至少给到 LATE 档，不能被波次规则压回去（两条取大）
        Asserts.atLeast("存活少时仍有 LATE 档", DiveScheduler.diveCapFor(5, 1), Tuning.DIVE_CAP_LATE);
    }

    /**
     * #4 击落俯冲旗舰 → 蜂群受惊，一段时间不放新蜜蜂离队（原版 {@code $127F}/{@code $1688}）。
     *
     * <p><b>守什么</b>：这和已有的「停火」（{@link Tuning#FLAGSHIP_SILENCE}）是两件事。
     * 停火只让已经飞出来的不开枪；受惊要让编队里的人也不敢出来——否则打掉旗舰
     * 没有任何喘息回报，玩家感受不到「打旗舰有用」。
     */
    private static void a40_flagshipKillShocksSwarm() {
        section("A40 击落旗舰蜂群受惊（#4）");

        // 用真实 World：让一只旗舰俯冲、击落它，然后看调度器是否被压住
        World w = freshWorld();
        Enemy flag = findByType(w, EnemyType.FLAGSHIP);
        Asserts.that("找到旗舰样本", flag != null, "null");
        if (flag == null) return;
        w.debugStartDive(flag);
        w.debugKill(flag);
        Asserts.that("击落俯冲旗舰后进入受惊", w.diveSchedulerShockTimer() > 0,
                "shock=" + w.diveSchedulerShockTimer());

        // 受惊要压住的是「新起飞」，不是已经飞出来的那批——旗舰的护卫此刻
        // 仍在俯冲中，它们不该被这条断言牵连。所以直接驱动调度器验证。
        List<Enemy> enemies = syntheticRow(EnemyType.PURPLE, 10, 40, Tuning.WORLD_W - 40);
        DiveScheduler s = new DiveScheduler(new Rand(3));
        s.setPlayerX(Tuning.WORLD_W / 2.0);
        s.setWave(1);
        s.reset(0.0);
        s.noteFlagshipKilled();

        List<Enemy> blocked = s.update(1.0, enemies, 20);
        Asserts.eq("受惊期间不发起新俯冲", blocked.size(), 0);

        // 计时会走完：场上没有俯冲者时每帧递减，走完后自动恢复出击。
        // 注意「恰好归零」的那一帧就会恢复，所以不能先跑固定次数再单独判一次。
        boolean resumed = false;
        for (int i = 0; i < 10 && !resumed; i++) {
            if (!s.update(1.0, enemies, 20).isEmpty()) resumed = true;
        }
        Asserts.that("受惊结束后恢复出击", resumed, "shock 走完后仍未出击");

        // 反向验证：把存活的编队压到狂暴阈值内，受惊应被旁路（原版 $1692）
        DiveScheduler s2 = new DiveScheduler(new Rand(3));
        s2.setPlayerX(Tuning.WORLD_W / 2.0);
        s2.setWave(1);
        s2.reset(0.0);
        s2.noteFlagshipKilled();
        List<Enemy> enraged = s2.update(1.0, enemies, Tuning.SHOCK_BYPASS_ALIVE);
        Asserts.that("残局狂暴时无视受惊", !enraged.isEmpty(),
                "aliveCount=" + Tuning.SHOCK_BYPASS_ALIVE + " 仍被受惊压住");
    }

    /**
     * #1 玩家子弹逼近时编队停住（原版 {@code $0936}）。
     *
     * <p><b>守什么</b>：这是 Galaxian 里玩家能「预判」的原因之一——子弹冲着某列
     * 上去时，编队会停一下，给玩家对齐窗口。如果完全不做，编队永远匀速横移，
     * 玩家只能赌运气。但停住必须是<b>有条件的</b>：子弹还在屏幕下方一路飞时
     * 也停，就变成编队卡死。
     */
    private static void a42_loopAndPivot() {
        section("A42 loop + pivot");
        World w = freshWorld();
        run(w, 1.5, Input.none());
        Enemy e = findByType(w, EnemyType.BLUE);
        w.debugStartDive(e);
        e.arcFrame = Tuning.ARC_DX.length;
        e.y = (Tuning.LOOP_MIN_Y + Tuning.LOOP_MAX_Y) / 2;
        double x0 = e.x;
        double y0 = e.y;
        w.debugStartLoop(e);
        boolean rose = false;
        for (int i = 0; i < 200 && e.loopAngle > 0; i++) {
            w.step(1.0 / 60, Input.none());
            if (e.y < y0 - 2) rose = true;
        }
        Asserts.that("loop arcs up", rose, "y0=" + y0);
        Asserts.that("loop returns to start",
                Math.abs(e.x - x0) < 1 && Math.abs(e.y - y0) < 1, "x=" + e.x);
        Asserts.that("loop done", e.loopDone, "a=" + e.loopAngle);

        World w2 = freshWorld();
        run(w2, 1.5, Input.none());
        double px = w2.player().x;
        Enemy lf = null;
        Enemy rt = null;
        for (Enemy o : w2.enemies()) {
            if (!o.isAlive() || o.type != EnemyType.BLUE) continue;
            if (lf == null && o.x < px - 20) lf = o;
            if (rt == null && o.x > px + 20) rt = o;
        }
        Asserts.that("found both sides", lf != null && rt != null, "px=" + px);
        w2.debugStartDive(lf);
        w2.debugStartDive(rt);
        lf.arcFrame = Tuning.ARC_DX.length;
        rt.arcFrame = Tuning.ARC_DX.length;
        lf.x = px - 40;
        rt.x = px + 40;
        lf.y = 90;
        rt.y = 90;
        w2.step(1.0 / 60, Input.none());
        double dl = lf.y - 90;
        double dr = rt.y - 90;
        Asserts.that("diver on player left sinks faster", dl > dr,
                "dl=" + dl + " dr=" + dr);
    }

    private static void a41_bulletPinsSwarm() {
        section("A41 子弹逼近时编队停住（#1）");

        // 基线：没有子弹时编队照常滚动
        World w = freshWorld();
        run(w, 1.6, Input.none());          // 等入场结束
        double s0 = w.swarmScroll();
        run(w, 0.5, Input.none());
        Asserts.that("无子弹时编队仍在滚动", Math.abs(w.swarmScroll() - s0) > 0.5,
                "s0=" + s0 + " s1=" + w.swarmScroll());

        // 找一只编队外星人，把子弹放到它正下方、且已进入编队高度带
        Enemy target = null;
        for (Enemy e : w.enemies()) {
            if (e.isAlive() && e.state == EnemyState.FORMATION) { target = e; break; }
        }
        Asserts.that("找到编队样本", target != null, "null");
        if (target == null) return;

        // 把子弹「钉」在编队下方一个行距处：vy=0 让它不飞走也不撞人，
        // 每帧重新按当前最低的编队外星人对齐，避免它自己上升后脱出高度带。
        double pinned0 = w.swarmScroll();
        for (int i = 0; i < 60; i++) {
            double lowest = -Double.MAX_VALUE;
            double cx = Double.NaN;
            for (Enemy e : w.enemies()) {
                if (!e.isAlive() || e.state != EnemyState.FORMATION) continue;
                if (e.y > lowest) { lowest = e.y; cx = e.x; }
            }
            if (!Double.isNaN(cx)) {
                w.player().bullet = new Bullet(cx, lowest + Tuning.ROW_GAP - 1, 2, 8, 0);
            }
            w.step(1.0 / 60, Input.none());
        }
        Asserts.eq("子弹正对该列时编队不动", w.swarmScroll(), pinned0, 1e-9);

        // 反向：子弹还在屏幕最下方（离编队远）时不该钉住
        w.player().bullet = new Bullet(target.x, Tuning.WORLD_H - 10, 2, 8, 0);
        double free0 = w.swarmScroll();
        run(w, 0.5, Input.none());
        Asserts.that("子弹未接近时编队照常滚动", Math.abs(w.swarmScroll() - free0) > 0.5,
                "free0=" + free0 + " free1=" + w.swarmScroll());
    }

    // ---------- A26 ----------

    private static World freshTwoPlayer() {
        World w = new World(12345L);
        w.startGame(true);
        return w;
    }

    /**
     * A26 双人轮流：各自计分、命数共享、被击毁即换人。
     *
     * <p>这里刻意断言「换人后分数不串」和「命数只有一份」两件事。
     * 双人模式最容易写错的地方就是轮换时把分数当成共享状态带走，
     * 或者给每人各发一套命——前者让对手的分被记到自己头上，
     * 后者直接把游戏难度减半。
     */
    private static void a26_twoPlayerAlternates() {
        section("A26 双人轮流");

        World w = freshTwoPlayer();
        Asserts.that("进入双人模式", w.twoPlayer(), "twoPlayer=false");
        Asserts.eq("开局轮到 1P", w.activePlayer(), 0);
        Asserts.eq("1P 初始 0 分", w.scoreOf(0), 0);
        Asserts.eq("2P 初始 0 分", w.scoreOf(1), 0);

        // 1P 打掉一只蜜蜂：分记在 1P 头上
        Enemy e1 = findByType(w, EnemyType.BLUE);
        Asserts.that("找到蓝蜂", e1 != null, "null");
        w.debugKill(e1);
        int p1 = w.scoreOf(0);
        Asserts.that("1P 得分 > 0", p1 > 0, "" + p1);
        Asserts.eq("2P 仍为 0", w.scoreOf(1), 0);

        // 1P 被击毁 → 换 2P 上场，分数各归各位
        int lives0 = w.lives();
        w.debugKillPlayer();
        Asserts.eq("命数共享，掉一条", w.lives(), lives0 - 1);
        Asserts.eq("换到 2P", w.activePlayer(), 1);
        Asserts.eq("换人后 1P 分不丢", w.scoreOf(0), p1);
        Asserts.that("当前分数就是 2P 的", w.score() == w.scoreOf(1), "" + w.score());

        // 2P 得分记到 2P 头上，1P 不变
        run(w, Tuning.RESPAWN_DELAY + 0.2, Input.none());
        Asserts.that("2P 复位回 PLAYING", w.state() == GameState.PLAYING,
                w.state().name());
        Enemy e2 = findByType(w, EnemyType.PURPLE);
        Asserts.that("找到紫蜂", e2 != null, "null");
        w.debugKill(e2);
        Asserts.that("2P 得分 > 0", w.scoreOf(1) > 0, "" + w.scoreOf(1));
        Asserts.eq("2P 得分不影响 1P", w.scoreOf(0), p1);

        // 2P 被击毁 → 换回 1P
        w.debugKillPlayer();
        Asserts.eq("换回 1P", w.activePlayer(), 0);
        Asserts.eq("再掉一条命", w.lives(), lives0 - 2);

        // 单人模式不该被换人逻辑影响
        World solo = freshWorld();
        Asserts.that("单人模式标记正确", !solo.twoPlayer(), "twoPlayer=true");
        solo.debugKillPlayer();
        Asserts.eq("单人掉命后仍是 1P", solo.activePlayer(), 0);
        Asserts.eq("单人模式 2P 分恒为 0", solo.scoreOf(1), 0);
    }

    /** A27 双人奖励命按两人合计分判定（命共享，进度也该按合力算）。 */
    private static void a27_twoPlayerBonusLifeByTotal() {
        section("A27 双人奖励命按合计分");

        World w = freshTwoPlayer();
        int lives0 = w.lives();

        // 单人各打到 4000：合计 8000，应已跨过 7000 阈值加一命
        w.debugSetScore(4000);
        w.debugKillPlayer();                 // 换人
        run(w, Tuning.RESPAWN_DELAY + 0.2, Input.none());
        w.debugSetScore(4000);
        Asserts.eq("合计 8000 前命数不变（尚未 step）", w.lives(), lives0 - 1);

        w.step(1.0 / 60, Input.none());
        Asserts.eq("合计跨 7000 加一命", w.lives(), lives0);
    }

    /**
     * A28 开场旋律事件（对齐原版）。
     *
     * <p>原版进战斗前先奏开场旋律，本作此前开局是静默的。这里断言事件确实
     * 登记了一次，且每次重开一局都会重新登记（不是只在首次启动时有）。
     */
    private static void a28_gameStartEvent() {
        section("A28 开场旋律事件（对齐原版）");

        // 1) 开局登记一次
        World w = new World(12345L);
        w.startGame();
        int startEvents = 0;
        for (GameEvent ev : w.drainEvents()) {
            if (ev == GameEvent.GAME_START) startEvents++;
        }
        Asserts.eq("开局登记一次开场旋律", startEvents, 1);

        // 2) 战斗中不会凭空再冒出来
        w.drainEvents();
        run(w, 2.0, Input.none());
        int duringPlay = 0;
        for (GameEvent ev : w.drainEvents()) {
            if (ev == GameEvent.GAME_START) duringPlay++;
        }
        Asserts.eq("战斗中不再登记开场旋律", duringPlay, 0);

        // 3) 重开一局应重新登记（玩家重开也要听到）
        w.startGame();
        int again = 0;
        for (GameEvent ev : w.drainEvents()) {
            if (ev == GameEvent.GAME_START) again++;
        }
        Asserts.eq("重开一局重新登记开场旋律", again, 1);
    }

    /**
     * A29 编队列位与横向滚动（对齐原版 $051B 表 + $093E HANDLE_SWARM_MOVEMENT）。
     *
     * <p>守两个此前都不成立的行为：
     * <ul>
     *   <li>旗舰行间距 3 列（原版表末行 {@code 40 02} = 列 6/9），此前是普通 1 列；</li>
     *   <li>编队以 1px / 4 帧的速度横向滚动并在边界反向，此前编队被钉死在槽位上。</li>
     * </ul>
     */
    private static void a29_swarmScroll() {
        section("A29 编队滚动与旗舰列位（对齐原版）");

        // ---- 1) 旗舰列位：2 架应相距 3 列 = 66px，关于中线对称 ----
        World w = freshWorld();
        double fx0 = 0, fx1 = 0;
        int n = 0;
        for (Enemy e : w.enemies()) {
            if (e.type.isFlagship()) {
                if (n == 0) fx0 = e.x; else fx1 = e.x;
                n++;
            }
        }
        Asserts.eq("旗舰数量 2", n, 2);
        Asserts.eq("旗舰间距 3 列", Math.abs(fx1 - fx0),
                Tuning.FLAGSHIP_COL_SPAN * Tuning.COL_GAP, 0.001);
        Asserts.eq("旗舰关于中线对称", (fx0 + fx1) / 2, Tuning.WORLD_W / 2.0, 0.001);

        // ---- 2) 蓝蜂行仍是 1 列间距（没有把旗舰规则带歪到其他行）----
        double b0 = -1, b1 = -1;
        for (Enemy e : w.enemies()) {
            if (e.type == EnemyType.BLUE) {
                if (b0 < 0) b0 = e.x;
                else if (b1 < 0) { b1 = e.x; break; }
            }
        }
        Asserts.eq("蓝蜂间距仍为 1 列", b1 - b0, Tuning.COL_GAP, 0.001);

        // ---- 3) 滚动速率：60Hz 下 4 帧动 1px ----
        double start = w.formationSway();
        for (int i = 0; i < 4; i++) w.step(1.0 / 60, Input.none());
        double after4 = w.formationSway();
        Asserts.eq("4 帧滚 1px", Math.abs(after4 - start), 1.0, 1e-9);

        // 只过 3 帧不该再动
        double before = w.formationSway();
        for (int i = 0; i < 3; i++) w.step(1.0 / 60, Input.none());
        Asserts.eq("不足 4 帧不动", w.formationSway(), before, 1e-9);

        // ---- 4) 撞到边界必须反向，且始终不越界 ----
        // 满编时最外侧蓝蜂 x=13/211、半宽 6 → 可滚范围 [-(13-6), 224-(211+6)] = [-7, 7]
        double lo = -(13 - Tuning.BEE_W / 2);
        double hi = Tuning.WORLD_W - (211 + Tuning.BEE_W / 2);
        World w2 = freshWorld();
        double minSway = 0, maxSway = 0;
        for (int i = 0; i < 60 * 20; i++) {
            w2.step(1.0 / 60, Input.none());
            minSway = Math.min(minSway, w2.formationSway());
            maxSway = Math.max(maxSway, w2.formationSway());
        }
        Asserts.that("滚动不越过左边界", minSway >= lo - 1e-9,
                "min=" + minSway + " lo=" + lo);
        Asserts.that("滚动不越过右边界", maxSway <= hi + 1e-9,
                "max=" + maxSway + " hi=" + hi);
        Asserts.that("20 秒内左右两端都走到了（说明会反向）",
                minSway <= lo + 1e-9 && maxSway >= hi - 1e-9,
                "min=" + minSway + " max=" + maxSway);

        // ---- 5) 旗舰涨到上限 10 架时要压缩列距、整体仍留在屏内 ----
        // 死套 3 列间距会把编队铺到 27 列（594px），远超 224 宽的屏幕
        World w3 = freshWorld();
        w3.debugRestartWave(Tuning.MAX_FLAGSHIPS);
        int fc = 0;
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        for (Enemy e : w3.enemies()) {
            if (!e.type.isFlagship()) continue;
            fc++;
            minX = Math.min(minX, e.x - Tuning.FLAG_W / 2);
            maxX = Math.max(maxX, e.x + Tuning.FLAG_W / 2);
        }
        Asserts.eq("上限旗舰数", fc, Tuning.MAX_FLAGSHIPS);
        Asserts.that("10 架旗舰不越左屏", minX >= 0, "minX=" + minX);
        Asserts.that("10 架旗舰不越右屏", maxX <= Tuning.WORLD_W, "maxX=" + maxX);
    }

}
