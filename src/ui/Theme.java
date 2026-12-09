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

    // ==================================================== ROM 原版调色板（索引，非 RGB）
    /**
     * NES 版 Galaxian 原版调色板<b>索引</b>表，8 组 × 4 色，取自 ROM 的 PRG+0x1B4。
     *
     * <p>证据链（详见 docs/06-rom-findings.md §11 与 §15.1，两侧独立成立）：
     * <ol>
     *   <li>静态反汇编：{@code LDA $E1B4,Y / STA $2007 / INY / CPY #$20} 循环，
     *       即把该表 32 字节顺序写入 PPU $3F00-$3F1F；</li>
     *   <li>运行时实证：自研 6502 核跑到 f700 帧后读回 $3F00-$3F1F，
     *       与该 32 字节<b>逐字节全等</b>。</li>
     * </ol>
     *
     * <p><b>这里刻意只存索引、不存 RGB</b>：索引→RGB 需要一张外部标准 NES 调色板表，
     * 本仓库没有内置、也未能在线取到，而 NES 复合输出本身随制式漂移。
     * 因此本表只能用于「原版用了哪几档色相、如何分组」这类比对，
     * <b>不能</b>当作已还原的原作配色直接渲染——上面那些 {@link #PLAYER}、
     * {@link #BLUE_BEE} 等仍是手调值。据现有证据不得对外称已还原原作配色。
     *
     * <p>组内顺序为 NES 惯例：[0]=该组共享的背景色 $3F00（本 ROM 为 $0F 黑），
     * [1..3]=该组三色。索引 $11=白、$16=蓝、$1A=青、$23=紫红、$27=深灰、$2C=绿、$30=红。
     *
     * <p>绑定关系（docs/06 §15.2 由属性表实测解出，非推断）：标题画面 $2000 表中
     * 第 7-11 行图案用组 0，第 12-13 行与底部 2×2 图案用组 2。
     */
    public static final int[][] NES_PALETTE = {
        {0x0F, 0x16, 0x30, 0x2C},   // BG 组 0
        {0x0F, 0x16, 0x11, 0x27},   // BG 组 1
        {0x0F, 0x23, 0x11, 0x27},   // BG 组 2
        {0x0F, 0x1A, 0x11, 0x27},   // BG 组 3
        {0x0F, 0x30, 0x11, 0x27},   // SPR 组 4
        {0x0F, 0x16, 0x11, 0x27},   // SPR 组 5
        {0x0F, 0x23, 0x11, 0x27},   // SPR 组 6
        {0x0F, 0x1A, 0x11, 0x27},   // SPR 组 7
    };
    // 注：ROM 把 $3F10/$3F14/$3F18/$3F1C 也写了 $0F，但硬件上这四格镜像自
    // $3F00/$3F04/$3F08/$3F0C，故「每行首字节恒 $0F」在读写两侧都成立。
    // 自研核的 raw pal[] 里这三格显示为 $00（写被重定向、原格未初始化），
    // 我第一版就是误抄了这个 raw 数组。tools/verify_theme_palette.py 会抓这种错。

    /** 原版背景色索引（$3F00 = $0F，NES 标准黑）。 */
    public static final int NES_BG_INDEX = 0x0F;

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
