package model;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 只读诊断探针：量化蜂群（敌人 AI）当前的「智力」表现，不改任何生产代码。
 *
 * <p>用法：{@code ./run.sh} 编译后可 {@code java -cp out model.AiProbe}。
 *
 * <p><b>为什么要多种子聚合</b>：单次 60 秒只有 5~8 发敌弹，命中率的抽样误差
 * 大到 ±20 个百分点，拿单次结果判断改动好坏等于掷硬币。这里固定跑
 * {@link #SEEDS} 个种子 × {@link #SECONDS} 秒，只报聚合值。
 *
 * <p>度量四件事：
 * <ol>
 *   <li><b>开火瞄准误差</b>：敌弹生成瞬间，发射者横向位置与玩家的距离。</li>
 *   <li><b>命中静止玩家的比例</b>：子弹 x 是否落在玩家判定宽度内。</li>
 *   <li><b>俯冲逼近度</b>：每次俯冲横向最接近玩家多少 px。</li>
 *   <li><b>损命</b>：玩家完全不动时的死亡次数（主要来自撞机）。</li>
 * </ol>
 */
public final class AiProbe {

    private static final int SEEDS = 5;
    private static final int SECONDS = 120;

    private AiProbe() {}

    public static void main(String[] args) {
        for (int wave : new int[]{1, 5}) {
            measure(wave);
        }
    }

    private static void measure(int wave) {
        final double playerHalf = (Tuning.PLAYER_W + Tuning.ENEMY_BULLET_W) / 2.0;

        int shots = 0, wouldHit = 0, alignedWithin8 = 0;
        int dives = 0, deaths = 0;
        double sumErr = 0, maxErr = 0, sumMinApproach = 0;
        int approachN = 0;

        for (int s = 1; s <= SEEDS; s++) {
            World w = new World(s * 7919L + wave);
            w.startGame();
            if (wave > 1) {
                for (int i = 1; i < wave; i++) w.debugRestartWave(2);
            }
            w.debugSetLives(99);
            w.debugMovePlayerTo(112);      // 屏幕正中，两侧对称，排除位置偏置
            int livesAtStart = w.lives();

            Map<Bullet, Boolean> seen = new IdentityHashMap<>();
            Map<Enemy, Double> minApproach = new IdentityHashMap<>();

            int steps = 60 * SECONDS;
            for (int i = 0; i < steps; i++) {
                w.step(1.0 / 60, Input.none());

                for (Enemy e : w.enemies()) {
                    if (!e.isAlive() || e.state != EnemyState.DIVING) continue;
                    double d = Math.abs(e.x - w.player().x);
                    Double prev = minApproach.get(e);
                    if (prev == null || d < prev) minApproach.put(e, d);
                }

                for (Bullet b : w.enemyBullets()) {
                    if (seen.containsKey(b)) continue;
                    seen.put(b, Boolean.TRUE);
                    shots++;
                    // 敌弹生成于发射者 e.x，所以子弹 x 与玩家 x 的偏差
                    // 就是「开火瞬间的瞄准误差」，不需要反查发射者。
                    double err = Math.abs(b.x - w.player().x);
                    sumErr += err;
                    maxErr = Math.max(maxErr, err);
                    if (err <= 8) alignedWithin8++;
                    if (err <= playerHalf) wouldHit++;
                }
            }

            dives += minApproach.size();       // 每次俯冲一个实例
            for (double v : minApproach.values()) sumMinApproach += v;
            approachN += minApproach.size();
            deaths += livesAtStart - w.lives();
        }

        System.out.println("=== 第 " + wave + " 波（" + SEEDS + " 种子 × " + SECONDS
                + " 秒，玩家固定在正中 x=112，不移动） ===");
        System.out.println("俯冲次数            : " + dives
                + String.format("（%.1f 次/分钟）", dives / (double) SEEDS / (SECONDS / 60.0)));
        System.out.println("玩家（不动）损命    : " + deaths
                + String.format("（%.1f 次/分钟）", deaths / (double) SEEDS / (SECONDS / 60.0)));
        System.out.println("敌弹发射数          : " + shots
                + String.format("（%.1f 发/分钟）", shots / (double) SEEDS / (SECONDS / 60.0)));
        if (shots > 0) {
            System.out.printf("发射时横向瞄准误差  : 平均 %.1f px，最大 %.1f px%n",
                    sumErr / shots, maxErr);
            System.out.printf("  ├ 误差 ≤8px（近似对准）: %d / %d = %.0f%%%n",
                    alignedWithin8, shots, 100.0 * alignedWithin8 / shots);
            System.out.printf("  └ 落在玩家宽度内（会命中静止玩家）: %d / %d = %.1f%%%n",
                    wouldHit, shots, 100.0 * wouldHit / shots);
        }
        if (approachN > 0) {
            System.out.printf("单次俯冲最接近玩家  : 平均 %.1f px（n=%d）%n",
                    sumMinApproach / approachN, approachN);
        }
        System.out.println();
    }
}
