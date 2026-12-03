package model;

/** 敌人四型（需求 C2）。分值不放在这里——计分归 {@link Scoring} 唯一管辖。 */
public enum EnemyType {

    // 参数依据原版 Galaxian（StrategyWiki 玩法页）：
    //   蓝蜂「最慢、俯冲时大范围扫掠转弯」；
    //   紫蜂「比蓝蜂更快、俯冲更直、更难躲」；
    //   红蜂「速度和蓝蜂相当」，作旗舰护卫贴身飞行。
    //   diveSpeedMul —— 纵向俯冲速度倍率
    //   swayStyle    —— 摆动风格系数，乘在个体随机 swayScale 上
    BLUE("蓝蜂", Tuning.BEE_W, Tuning.BEE_H, 1.00, 1.35),
    PURPLE("紫蜂", Tuning.BEE_W, Tuning.BEE_H, 1.25, 0.50),
    RED("红蜂", Tuning.BEE_W, Tuning.BEE_H, 1.00, 0.90),
    FLAGSHIP("旗舰", Tuning.FLAG_W, Tuning.FLAG_H, 0.95, 0.90);

    private final String label;
    private final double w;
    private final double h;
    private final double diveSpeedMul;
    private final double swayStyle;

    EnemyType(String label, double w, double h, double diveSpeedMul, double swayStyle) {
        this.label = label;
        this.w = w;
        this.h = h;
        this.diveSpeedMul = diveSpeedMul;
        this.swayStyle = swayStyle;
    }

    public String label() { return label; }
    public double w() { return w; }
    public double h() { return h; }

    /** 各兵种俯冲纵向速度倍率（原版：紫蜂更快，蓝/红相当）。 */
    public double diveSpeedMul() { return diveSpeedMul; }

    /** 各兵种俯冲摆动风格（原版：蓝蜂大扫掠、紫蜂更直）。 */
    public double swayStyle() { return swayStyle; }

    /** 红蜂是旗舰的护卫来源（需求 C9）。 */
    public boolean isEscortSource() { return this == RED; }

    public boolean isFlagship() { return this == FLAGSHIP; }
}
