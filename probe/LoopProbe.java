package model;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * 只读诊断探针：量化「翻跟头」（loop the loop）实际发生在多高的位置，
 * 以及起翻点离玩家还有多远。不改任何生产代码。
 *
 * <p>用法：{@code javac -d out -cp out probe/LoopProbe.java && java -cp out model.LoopProbe}
 *
 * <p><b>为什么要量化</b>：起翻条件是「弧走完 + y 落在带内 + 每帧 30% 概率」。
 * 每帧都掷一次骰子意味着蜜蜂刚进带就会几乎立刻命中，所以起翻高度会紧贴
 * {@code LOOP_MIN_Y}（带上沿），而不是均匀分布在整条带里。想看真实分布，
 * 只能实测。
 */
public final class LoopProbe {

    private static final int SEEDS = 5;
    private static final int SECONDS = 120;

    private LoopProbe() {}

    public static void main(String[] args) {
        measure(1);
        measure(5);
    }

    private static void measure(int wave) {
        int loops = 0;
        int inBandAtEntry = 0;
        double sumY = 0, minY = Double.MAX_VALUE, maxY = -1;
        double sumGap = 0, minGap = Double.MAX_VALUE, maxGap = -1;

        for (int s = 1; s <= SEEDS; s++) {
            World w = new World(s * 7919L + wave);
            w.startGame();
            if (wave > 1) {
                for (int i = 1; i < wave; i++) w.debugRestartWave(2);
            }
            w.debugSetLives(9999);
            w.debugMovePlayerTo(112);

            // 记录上一次看到的 loopAngle，检测 0 -> >0 的跳变即「起翻」
            Map<Enemy, Double> prevAngle = new IdentityHashMap<>();

            for (int i = 0; i < 60 * SECONDS; i++) {
                w.step(1.0 / 60, Input.none());
                for (Enemy e : w.enemies()) {
                    if (!e.isAlive()) { prevAngle.remove(e); continue; }
                    double a = e.loopAngle;
                    Double before = prevAngle.get(e);
                    prevAngle.put(e, a);
                    if (before == null || before > 0 || a <= 0) continue;

                    // 起翻瞬间：loopCy 就是此刻的 y
                    loops++;
                    double y = e.loopCy;
                    double gap = Tuning.PLAYER_Y - y;
                    sumY += y; sumGap += gap;
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                    minGap = Math.min(minGap, gap); maxGap = Math.max(maxGap, gap);
                    if (y > Tuning.LOOP_MIN_Y && y < Tuning.LOOP_MAX_Y) inBandAtEntry++;
                }
                // 清理已消失的敌人引用，避免 IdentityHashMap 无限增长
                if (prevAngle.size() > 64) prevAngle.keySet().removeIf(x -> !x.isAlive());
            }
        }

        System.out.println("=== 第 " + wave + " 波（" + SEEDS + " 种子 × " + SECONDS
                + " 秒，玩家固定在正中 x=112，不移动） ===");
        System.out.println("翻跟头次数          : " + loops);
        System.out.println("起翻带 LOOP_MIN_Y..MAX_Y: " + Tuning.LOOP_MIN_Y
                + " .. " + Tuning.LOOP_MAX_Y
                + "（玩家 y=" + Tuning.PLAYER_Y + "）");
        if (loops > 0) {
            System.out.printf("起翻 y 分布         : 平均 %.1f，范围 %.1f..%.1f%n",
                    sumY / loops, minY, maxY);
            System.out.printf("起翻点离玩家纵向距离: 平均 %.1f px，范围 %.1f..%.1f px%n",
                    sumGap / loops, minGap, maxGap);
            System.out.printf("起翻时仍落在带内    : %d / %d = %.0f%%%n",
                    inBandAtEntry, loops, 100.0 * inBandAtEntry / loops);
            System.out.printf("回环上拱顶点离玩家  : 平均 %.1f px（含 2R=%.0f 上拱）%n",
                    sumGap / loops + 2 * Tuning.LOOP_RADIUS, 2 * Tuning.LOOP_RADIUS);
        }
        System.out.println();
    }
}
