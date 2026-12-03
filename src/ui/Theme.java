package ui;

import java.awt.Color;

/**
 * 设计令牌的唯一出处：配色、字号梯度、像素缩放。
 *
 * <p>颜色刻意贴近 FC 版 Galaxian：背景近纯黑（原版为深蓝黑）、玩家炮台青蓝、
 * 蓝蜂蓝白、紫蜂品红、红蜂红橙、旗舰黄绿。集中在这里而不是散落进绘制代码，
 * 是为了 {@code UiSelfTest} 能对"某兵种必须用某颜色"直接断言。
 *
 * <p><b>为什么要有字号梯度</b>：HUD 显得业余，最常见的原因不是字体不好看，
 * 而是同一角色（标题/数值/标签）在不同地方用了几个接近但不相同的字号。
 * 这里把字号收敛成有限几档，绘制代码只允许引用令牌。
 */
public final class Theme {

    private Theme() {}

    /**
     * 像素放大倍数：1 个逻辑像素画成 SCALE×SCALE 物理像素。
     *
     * <p>逻辑尺寸固定 224×256（{@link model.Tuning#WORLD_W}/{@link model.Tuning#WORLD_H}），
     * 放大倍数只影响观感，不改动任何规则常量，所以调这里不会影响碰撞、速度、计分。
     *
     * <p>SCALE=3 时画面 672×768，在常见屏幕上留有余量；这是刻意选的非整数缩放友好值，
     * 让像素块保持锐利（用整数倍缩放 + 最近邻插值，绝不做双线性模糊）。
     */
    public static final int SCALE = 3;

    /** 字号与间距的设计基准倍数。 */
    private static final int BASE_SCALE = 3;

    /** 把基准倍数下设计的像素值换算到当前 SCALE。 */
    public static int px(int base) {
        return (base * SCALE + BASE_SCALE / 2) / BASE_SCALE;
    }

    // ============================================================ 字号梯度
    /** 主标题。 */
    public static final int FONT_TITLE = px(20);
    /** 区块标题 / 大数字（分数）。 */
    public static final int FONT_HEAD = px(13);
    /** 正文。 */
    public static final int FONT_BODY = px(11);
    /** 标签、辅助说明。 */
    public static final int FONT_LABEL = px(9);

    // ============================================================ 间距
    /** 小间距。 */
    public static final int GAP_S = px(6);
    /** 中间距。 */
    public static final int GAP_M = px(12);
    /** 大间距。 */
    public static final int GAP_L = px(20);

    // ============================================================ 配色
    /** 战场底色：近纯黑，带一点冷调，模仿 FC 黑底。 */
    public static final Color BG = new Color(0x08, 0x08, 0x10);
    /** HUD 文字主色（原版为白色）。 */
    public static final Color TEXT = new Color(0xE8, 0xE8, 0xF0);
    /** 次要文字（已淡出提示）。 */
    public static final Color TEXT_DIM = new Color(0x70, 0x70, 0x88);
    /** 高亮/选中/新纪录。 */
    public static final Color ACCENT = new Color(0xFF, 0xD0, 0x30);
    /** 玩家炮台：青蓝，原版 Galaxip 就是这个色系。 */
    public static final Color PLAYER = new Color(0x50, 0xC8, 0xFF);
    /** 玩家子弹。 */
    public static final Color PLAYER_BULLET = new Color(0xFF, 0xFF, 0xE0);
    /** 敌人子弹：橙红，和背景强对比，必须一眼可辨（手感关键）。 */
    public static final Color ENEMY_BULLET = new Color(0xFF, 0x50, 0x30);
    /** 蓝蜂：蓝白。 */
    public static final Color BLUE_BEE = new Color(0x50, 0x80, 0xFF);
    /** 紫蜂：品红。 */
    public static final Color PURPLE_BEE = new Color(0xC0, 0x50, 0xE0);
    /** 红蜂：红橙，护卫身份要醒目。 */
    public static final Color RED_BEE = new Color(0xFF, 0x50, 0x40);
    /** 旗舰：黄绿。 */
    public static final Color FLAGSHIP = new Color(0x90, 0xE0, 0x40);
    /** 星空点缀。 */
    public static final Color STAR = new Color(0x30, 0x30, 0x50);

    /** 按兵种取色。 */
    public static Color colorOf(model.EnemyType t) {
        switch (t) {
            case BLUE: return BLUE_BEE;
            case PURPLE: return PURPLE_BEE;
            case RED: return RED_BEE;
            case FLAGSHIP: return FLAGSHIP;
            default: return TEXT;
        }
    }

    /**
     * 粒子爆炸色。
     *
     * <p>序号由内核给定（{@code World.spawnBurst} 调用处）：1=蓝 2=紫 3=红 4=旗舰 5=玩家死亡。
     * UI 只负责映射成颜色，不含任何语义判断。
     */
    public static Color explosion(int colorIdx) {
        switch (colorIdx) {
            case 1: return BLUE_BEE;
            case 2: return PURPLE_BEE;
            case 3: return RED_BEE;
            case 4: return FLAGSHIP;
            case 5: return PLAYER;
            default: return ACCENT;
        }
    }
}
