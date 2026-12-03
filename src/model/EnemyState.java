package model;

/** 蜜蜂状态机（需求 §3.4）。 */
public enum EnemyState {

    /** 在编队槽位上，静止悬停，<b>不开火</b>（需求 C7）。 */
    FORMATION,
    /** 脱队俯冲，可开火，分数翻倍。 */
    DIVING,
    /** 俯冲飞出屏幕后从顶部飞回槽位，途中不开火。 */
    RETURNING,
    /** 向上逃离屏幕（仅旗舰，需求 C14）。 */
    ESCAPING,
    /** 已死亡/已逃逸，不再参与任何判定。 */
    DEAD
}
