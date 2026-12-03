package model;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 只读诊断探针：量化「横向对准门」的可满足性，给出容差取值的实测依据。
 *
 * <p>用法：{@code javac -d out $(find src -name '*.java') probe/AimProbe.java} 后
 * {@code java -cp out model.AimProbe}。
 *
 * <p>背景：给蜜蜂加了「横向对准玩家才开火」（A①）后，实测 60 秒只开火 0~2 发。
 * 要判断该调哪里，得知道每次俯冲在可开火纵深带内的<b>横向最小残差</b>分布：
 * 残差若普遍在 40px 以上，说明不是容差太小而是俯冲根本不收敛；若大部分
 * 落在 10~20px，那就是容差定得偏紧。
 */
public final class AimProbe {

    private AimProbe() {}

    public static void main(String[] args) {
        for (int wave : new int[]{1, 5}) {
            System.out.println("=== 第 " + wave + " 波（玩家固定 x=112，不移动，60 秒） ===");
            measure(wave);
            System.out.println();
        }
    }

    private static void measure(int wave) {
        World w = new World(20240501L + wave);
        w.startGame();
        if (wave > 1) {
            for (int i = 1; i < wave; i++) w.debugRestartWave(2);
        }
        w.debugSetLives(99);
        w.debugMovePlayerTo(112);

        double dt = 1.0 / 60;
        double bandNear = Tuning.ENEMY_FIRE_Y_NEAR;
        double bandFar = Tuning.ENEMY_FIRE_Y_LIMIT;

        // 每次俯冲在亚开火带内的横向最小残差
        List<Double> mins = new ArrayList<Double>();
        Map<Enemy, Double> curMin = new IdentityHashMap<Enemy, Double>();
        Map<Enemy, Boolean> counted = new IdentityHashMap<Enemy, Boolean>();
        List<Double> entryResiduals = new ArrayList<Double>();
        Map<Enemy, Boolean> entered = new IdentityHashMap<Enemy, Boolean>();

        int bullets = 0;
        int lastBullets = 0;

        for (int f = 0; f < 60 * 60; f++) {
            w.step(dt, Input.none());
            int now = w.enemyBullets().size();
            if (now > lastBullets) bullets += now - lastBullets;
            lastBullets = now;

            for (Enemy e : w.enemies()) {
                boolean diving = e.isAlive() && e.state == EnemyState.DIVING;
                if (!diving) {
                    Double m = curMin.remove(e);
                    if (m != null && !Boolean.TRUE.equals(counted.get(e))) {
                        mins.add(m);
                    }
                    entered.remove(e);
                    continue;
                }
                if (e.y > bandNear && e.y < bandFar) {
                    double d = Math.abs(e.x - w.player().x);
                    Double prev = curMin.get(e);
                    if (prev == null || d < prev) curMin.put(e, d);
                    if (!Boolean.TRUE.equals(entered.get(e))) {
                        entered.put(e, Boolean.TRUE);
                        entryResiduals.add(d);
                    }
                }
            }
        }
        for (Double m : curMin.values()) mins.add(m);

        System.out.printf("可开火带 y ∈ (%.0f, %.0f)，带宽 %.0fpx%n", bandNear, bandFar, bandFar - bandNear);
        System.out.printf("俯冲次数（进过带）: %d%n", entryResiduals.size());
        System.out.printf("实际发射敌弹: %d 发%n", bullets);

        double s = 0;
        for (double d : entryResiduals) s += d;
        System.out.printf("进带瞬间横向残差: 平均 %.1fpx%n",
                entryResiduals.isEmpty() ? 0 : s / entryResiduals.size());

        StringBuilder sb = new StringBuilder();
        for (double d : mins) sb.append(String.format("%.1f ", d));
        System.out.println("每次俯冲的带内最小残差: " + sb.toString().trim());

        System.out.println("容差 → 整次俯冲里至少有一帧落在容差内（=能开火）的比例:");
        for (double tol = 4; tol <= 32; tol += 4) {
            int hit = 0;
            for (double m : mins) if (m <= tol) hit++;
            System.out.printf("  %4.0fpx : %2d / %2d = %3.0f%%%n", tol, hit, mins.size(),
                    mins.isEmpty() ? 0 : 100.0 * hit / mins.size());
        }
    }
}
