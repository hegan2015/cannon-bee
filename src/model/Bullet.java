package model;

/** 子弹。玩家弹向上、敌弹向下，用同一类型表示，方向由速度符号决定。 */
public final class Bullet {

    public double x;
    public double y;
    public final double w;
    public final double h;
    /** 负值向上（玩家），正值向下（敌人）。 */
    public final double vy;

    public Bullet(double x, double y, double w, double h, double vy) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.vy = vy;
    }

    public Rect box() {
        return new Rect(x - w / 2, y, w, h);
    }

    /** 玩家子弹：向 y 负方向飞。 */
    public static Bullet playerBullet(double cx, double cy) {
        return new Bullet(cx, cy - Tuning.PLAYER_BULLET_H, Tuning.PLAYER_BULLET_W,
                Tuning.PLAYER_BULLET_H, -Tuning.PLAYER_BULLET_SPEED);
    }

    /** 敌弹：向 y 正方向飞，速度随波次提升。 */
    public static Bullet enemyBullet(double cx, double cy, int wave) {
        double vy = Tuning.ENEMY_BULLET_BASE_SPEED + Tuning.ENEMY_BULLET_PER_WAVE * wave;
        return new Bullet(cx, cy, Tuning.ENEMY_BULLET_W, Tuning.ENEMY_BULLET_H, vy);
    }
}
