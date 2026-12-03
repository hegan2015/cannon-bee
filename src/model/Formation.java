package model;

import java.util.ArrayList;
import java.util.List;

/**
 * 编队槽位表。一次性构建，之后只读结构、读写占用。
 *
 * <p>布局见需求 §3.2：顶部 2 旗舰、6 红、8 紫、3×10 蓝，共 46。
 * 旗舰数可因逃逸累加（上限 10），只有旗舰那一行会变宽。
 */
public final class Formation {

    private final List<Slot> slots = new ArrayList<>();

    public Formation(int flagshipCount, Rand rand) {
        build(flagshipCount, rand);
    }

    private void build(int flagshipCount, Rand rand) {
        slots.clear();
        int flags = Math.max(1, Math.min(flagshipCount, Tuning.MAX_FLAGSHIPS));
        int row = 0;

        addRow(EnemyType.FLAGSHIP, flags, row++, rand);
        addRow(EnemyType.RED, Tuning.RED_COUNT, row++, rand);
        addRow(EnemyType.PURPLE, Tuning.PURPLE_COUNT, row++, rand);
        for (int r = 0; r < Tuning.BLUE_ROWS; r++) {
            addRow(EnemyType.BLUE, Tuning.BLUE_PER_ROW, row++, rand);
        }
    }

    private void addRow(EnemyType type, int n, int row, Rand rand) {
        double y = Tuning.FORM_TOP + row * Tuning.ROW_GAP;
        double cx = Tuning.WORLD_W / 2.0;
        double gap = columnGapCols(type, n) * Tuning.COL_GAP;
        for (int i = 0; i < n; i++) {
            // 居中：第 i 个的 x = cx + (i - (n-1)/2) * 列间距
            double x = cx + (i - (n - 1) / 2.0) * gap;
            int idx = slots.size();
            Slot s = new Slot(idx, type, x, y);

            double divePhase = rand.next() * Math.PI * 2;
            double wigglePhase = rand.next() * Math.PI * 2;
            double fireTimer = Tuning.ENEMY_FIRE_MIN + rand.next() * Tuning.ENEMY_FIRE_RAND;
            // 摆动风格随机：让有的蜜蜂笔直扑击、有的绕弧线蛇形接近
            double swayScale = Tuning.SWAY_SCALE_MIN
                    + rand.next() * (Tuning.SWAY_SCALE_MAX - Tuning.SWAY_SCALE_MIN);

            Enemy e;
            if (type.isFlagship()) {
                e = Enemy.flagship(idx, x, y, divePhase, wigglePhase, fireTimer, swayScale);
            } else {
                e = new Enemy(type, idx, x, y, divePhase, wigglePhase, fireTimer, swayScale);
            }
            s.occupant = e;
            slots.add(s);
        }
    }

    /**
     * 每行相邻两列的间距（以 {@link Tuning#COL_GAP} 为单位）。
     *
     * <p>只有旗舰行特殊：原版 $051B 表把它们放在列 6/9，相隔 3 列。但本项目
     * 允许旗舰因逃逸累加涨到 {@link Tuning#MAX_FLAGSHIPS} 只，10 架 × 3 列 = 27 列
     * 会远远铺出 224px 的屏幕外。所以这里做「够用就用 3 列，不够就压到能放下」：
     * 2 架旗舰严格复刻原版 3 列间距（x = 79 / 145），数量涨上去才逐级收紧。
     * 否则编队首位就在屏幕外，横向滚动的边界判据会永远成立，整团卡在一边。
     */
    private static int columnGapCols(EnemyType type, int n) {
        if (!type.isFlagship() || n < 2) return 1;
        // (n-1) * span * COL_GAP + 机身宽 <= 屏宽，解出最多能放几列
        int fit = (int) ((Tuning.WORLD_W - Tuning.FLAG_W) / ((n - 1) * Tuning.COL_GAP));
        return Math.max(1, Math.min(Tuning.FLAGSHIP_COL_SPAN, fit));
    }

    public List<Slot> slots() {
        return slots;
    }

    public Slot get(int i) {
        return slots.get(i);
    }

    public int size() {
        return slots.size();
    }

    /** 仍在编队（未被清空）的敌人。 */
    public List<Enemy> aliveEnemies() {
        List<Enemy> out = new ArrayList<>();
        for (Slot s : slots) {
            if (!s.isEmpty()) out.add(s.occupant);
        }
        return out;
    }

    public int aliveCount() {
        int n = 0;
        for (Slot s : slots) {
            if (!s.isEmpty()) n++;
        }
        return n;
    }

    /** 清场判定：所有槽位都空了（需求 §3.7）。 */
    public boolean isCleared() {
        return aliveCount() == 0;
    }

    /** 某种类型在编队中的存活数（不含已俯冲离开的）。 */
    public int formationCount(EnemyType type) {
        int n = 0;
        for (Slot s : slots) {
            if (!s.isEmpty() && s.occupant.type == type
                    && s.occupant.state == EnemyState.FORMATION) {
                n++;
            }
        }
        return n;
    }
}
