package model;

/**
 * 只读诊断探针：测「每次俯冲到底有多少比例会翻跟头」，以及起翻高度分布。
 *
 * <p>用法：{@code javac -d out -cp out probe/LoopRateProbe.java && java -cp out model.LoopRateProbe}
 *
 * <p><b>为什么要测这个</b>：起翻判定写的是 {@code rand.next() < LOOP_CHANCE}，
 * 但它嵌在每帧都会执行的 DIVING 分支里。若真是每帧掷一次，那么蜜蜂在带内
 * 停留 30 帧，至少翻一次的概率是 {@code 1-(1-0.3)^30 ≈ 100%}——「30% 概率」
 * 实际等于「必然翻」。要判断究竟是不是这样，只能一只一只地数。
 *
 * <p>做法：每轮试验只强制一只蓝蜂起飞，然后只跟踪这一只，看它整段俯冲里
 * {@code loopDone} 有没有变成 true。其它蜜蜂的翻跟头不参与统计，避免干扰。
 */
public final class LoopRateProbe {

    private static final int TRIALS = 150;

    private LoopRateProbe() {}

    public static void main(String[] args) {
        measure(1);
        measure(5);
    }

    private static void measure(int wave) {
        int dives = 0, flipped = 0;
        double sumY = 0, minY = Double.MAX_VALUE, maxY = -1;

        for (int t = 0; t < TRIALS; t++) {
            World w = new World(1013L * (t + 1) + wave);
            w.startGame();
            if (wave > 1) {
                w.debugSetWave(wave);
                w.debugRestartWave(2);
            }
            w.debugSetLives(9999);
            w.debugMovePlayerTo(112);

            // 先让编队稳定，避免刚开局就起飞导致的边界情形
            for (int i = 0; i < 60; i++) w.step(1.0 / 60, Input.none());

            Enemy e = null;
            for (Enemy x : w.enemies()) {
                if (x.isAlive() && x.state == EnemyState.FORMATION
                        && x.type == EnemyType.BLUE) {
                    e = x;
                    break;
                }
            }
            if (e == null) continue;

            w.debugStartDive(e);
            dives++;

            boolean did = false;
            for (int i = 0; i < 60 * 8; i++) {
                w.step(1.0 / 60, Input.none());
                if (e.loopDone) { did = true; break; }
                if (e.state != EnemyState.DIVING) break;
            }
            if (did) {
                flipped++;
                sumY += e.loopCy;
                minY = Math.min(minY, e.loopCy);
                maxY = Math.max(maxY, e.loopCy);
            }
        }

        System.out.println("=== 第 " + wave + " 波（单只蓝蜂强制起飞 × " + TRIALS + " 轮） ===");
        System.out.println("起翻带          : " + Tuning.LOOP_MIN_Y + " .. " + Tuning.LOOP_MAX_Y
                + "（玩家 y=" + Tuning.PLAYER_Y + "，带高 "
                + (Tuning.LOOP_MAX_Y - Tuning.LOOP_MIN_Y) + "px）");
        System.out.println("俯冲样本        : " + dives);
        System.out.printf("其中翻了跟头    : %d / %d = %.0f%%%n",
                flipped, dives, dives > 0 ? 100.0 * flipped / dives : 0);
        if (flipped > 0) {
            System.out.printf("起翻 y 分布     : 平均 %.1f，范围 %.1f..%.1f%n",
                    sumY / flipped, minY, maxY);
            System.out.printf("起翻离玩家纵向  : 平均 %.1f px%n",
                    Tuning.PLAYER_Y - sumY / flipped);
            System.out.printf("起翻点占带高位置: %.0f%%（0%%=带上沿，100%%=带下沿）%n",
                    100.0 * (sumY / flipped - Tuning.LOOP_MIN_Y)
                            / (Tuning.LOOP_MAX_Y - Tuning.LOOP_MIN_Y));
        }
        System.out.println();
    }
}
