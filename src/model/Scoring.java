package model;

/**
 * 计分表。需求 C8/C10 的原版数值，全项目唯一出处。
 *
 * <p>为什么单独成类而不是塞进 {@link Tuning}：计分有「按状态/按护卫数分支」
 * 的逻辑，不只是常量；逻辑和常量混在一起，改一个数要翻两个文件。
 */
public final class Scoring {

    private Scoring() {}

    /**
     * 击毁一只敌人的得分。
     *
     * <p>旗舰的分数在<b>击落瞬间</b>结算，因此「先打护卫再打旗舰」能拿 800（需求 C10）。
     */
    public static int scoreOf(Enemy e) {
        boolean diving = e.state == EnemyState.DIVING;

        switch (e.type) {
            case BLUE:
                return diving ? Tuning.SCORE_BLUE_DIVING : Tuning.SCORE_BLUE_FORMATION;
            case PURPLE:
                return diving ? Tuning.SCORE_PURPLE_DIVING : Tuning.SCORE_PURPLE_FORMATION;
            case RED:
                return diving ? Tuning.SCORE_RED_DIVING : Tuning.SCORE_RED_FORMATION;
            case FLAGSHIP:
                return flagshipScore(e, diving);
            default:
                return 0;
        }
    }

    private static int flagshipScore(Enemy e, boolean diving) {
        if (!diving) return Tuning.SCORE_FLAG_FORMATION;
        if (e.escorts == 2) return Tuning.SCORE_FLAG_2_ESCORTS;
        if (e.escorts == 1) return Tuning.SCORE_FLAG_1_ESCORT;
        // escorts == 0：区分「起飞就单飞」与「起飞带 2 个但都被打掉」
        if (e.escortsAtDive == 2) return Tuning.SCORE_FLAG_ESCORTS_KILLED;
        return Tuning.SCORE_FLAG_SOLO;
    }
}
