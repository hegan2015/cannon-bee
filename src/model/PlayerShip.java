package model;

/** 玩家炮台。只能左右移动、同屏最多 1 发子弹（需求 C3/C4）。 */
public final class PlayerShip {

    public double x;
    public final double y;
    /** 唯一在飞的子弹；null 表示可以再发。 */
    public Bullet bullet;
    public double cooldown;

    public PlayerShip() {
        this.x = Tuning.WORLD_W / 2.0;
        this.y = Tuning.PLAYER_Y;
        this.bullet = null;
        this.cooldown = 0;
    }

    /**
     * 尝试开火。
     *
     * <p>三个守卫的<b>顺序不能换</b>（架构文档 §4.4）：先看有没有在飞的子弹，
     * 再看冷却。反过来会让「子弹在场」被冷却掩盖，但结果一样，所以顺序其实
     * 只影响可读性——真正致命的是<b>三个释放出口漏任何一个</b>，
     * 那样玩家就永远打不出第二发。
     *
     * @return 是否真的发射了
     */
    public boolean tryFire() {
        if (bullet != null) return false;   // C4：同屏仅 1 发
        if (cooldown > 0) return false;
        bullet = Bullet.playerBullet(x, y - Tuning.PLAYER_H / 2);
        cooldown = Tuning.FIRE_COOLDOWN;
        return true;
    }

    /** 左右移动并夹紧在战场内。 */
    public void move(double dir, double dt) {
        double half = Tuning.PLAYER_W / 2;
        x += dir * Tuning.PLAYER_SPEED * dt;
        if (x < half) x = half;
        double max = Tuning.WORLD_W - half;
        if (x > max) x = max;
    }

    public void tickCooldown(double dt) {
        if (cooldown > 0) {
            cooldown -= dt;
            if (cooldown < 0) cooldown = 0;
        }
    }

    /** 子弹消失的统一出口：命中、飞出顶部、玩家死亡都走这里。 */
    public void clearBullet() {
        bullet = null;
    }

    /** 渲染用的机身包围盒（完整尺寸）。 */
    public Rect box() {
        return Rect.centered(x, y, Tuning.PLAYER_W, Tuning.PLAYER_H);
    }

    /**
     * 碰撞判定盒，刻意小于机身。
     *
     * <p>原版玩家判定明显比机身小，擦边不死。用完整 16x12 判定会让人
     * 觉得「明明没碰到就死了」，是这类复刻手感变差最常见的原因。
     */
    public Rect hitBox() {
        return Rect.centered(x, y, Tuning.PLAYER_HIT_W, Tuning.PLAYER_HIT_H);
    }
}
