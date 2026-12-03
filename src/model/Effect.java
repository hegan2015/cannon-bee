package model;

/** 爆炸粒子。纯数据，没有行为。 */
public final class Effect {

    public double x;
    public double y;
    public final double vx;
    public final double vy;
    public double life;
    public final int color;   // 0=A 色，由 UI 按敌人类型映射
    /** 粒子边长（逻辑像素）。普通爆炸为 1；玩家被炸毁时更大，才看得出"大炮炸了"。 */
    public final int size;
    /** 出生时的寿命。UI 用它把 life 归一化，做尺寸衰减。 */
    public final double maxLife;

    public Effect(double x, double y, double vx, double vy, double life, int color) {
        this(x, y, vx, vy, life, color, 1);
    }

    public Effect(double x, double y, double vx, double vy, double life, int color, int size) {
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.life = life;
        this.maxLife = life;
        this.color = color;
        this.size = size;
    }
}
