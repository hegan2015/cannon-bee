package model;

/**
 * 平衡性探针：用一个「会躲」的机器人跑整局，回答一个测试断言回答不了的问题——
 * 这游戏能不能玩下去？如果机器人也活不过 10 秒，说明俯冲参数过凶。
 *
 * <p>策略刻意简单：瞄准最近的编队敌人；当有敌人俯冲到危险距离时朝反方向躲。
 * 它不需要打得好看，只需要证明「有活路」。
 */
public final class BalanceProbe {

    private BalanceProbe() {}

    public static void main(String[] args) {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 42L;
        run(seed, 240.0);
    }

    static void run(long seed, double seconds) {
        World w = new World(seed);
        w.startGame();
        double dt = 1.0 / 60.0;
        int deaths = 0;
        int maxWave = 1;
        int lastLives = w.lives();

        for (double t = 0; t < seconds; t += dt) {
            if (w.state() == GameState.GAME_OVER) break;
            if (w.state() == GameState.PAUSED) { w.togglePause(); }

            BalanceAgent.Act act = BalanceAgent.decide(w);
            w.step(dt, Input.of(act.left(), act.right(), act.fire()));

            if (w.lives() < lastLives) { deaths++; lastLives = w.lives(); }
            maxWave = Math.max(maxWave, w.wave());
        }

        System.out.printf("种子=%d 用时=%.1fs 波次=%d 得分=%d 死亡=%d 存活敌机=%d 状态=%s%n",
                seed, seconds, maxWave, w.score(), deaths, w.aliveCount(), w.state());
    }

    /** 极简决策：活着比打中重要。 */
    static final class BalanceAgent {

        record Act(boolean left, boolean right, boolean fire) {}

        static Act decide(World w) {
            PlayerShip p = w.player();
            double px = p.x;
            double threatX = Double.NaN;
            double nearest = 1e9;
            Enemy target = null;
            double bestScore = -1e9;

            for (Enemy e : w.enemies()) {
                if (!e.isAlive()) continue;
                // 威胁：俯冲中且已接近玩家高度
                if (e.state == EnemyState.DIVING && e.y > Tuning.WORLD_H * 0.55) {
                    double d = Math.abs(e.x - px);
                    if (d < 40 && d < nearest) { nearest = d; threatX = e.x; }
                }
                // 目标：编队里的优先（好打），俯冲的次之
                double pri = (e.state == EnemyState.FORMATION ? 100 : 40) - Math.abs(e.x - px) * 0.1;
                if (pri > bestScore) { bestScore = pri; target = e; }
            }

            boolean left = false, right = false;
            if (!Double.isNaN(threatX)) {
                // 躲：远离威胁
                if (threatX > px) left = true; else right = true;
            } else if (target != null) {
                double dx = target.x - px;
                if (dx < -2) left = true; else if (dx > 2) right = true;
            }
            boolean fire = target != null && Math.abs(target.x - px) < 5;
            return new Act(left, right, fire);
        }
    }
}
