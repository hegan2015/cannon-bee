package ui;

import java.awt.Color;
import java.awt.Graphics2D;

/**
 * NES《Galaxian》原始点阵字模的文字渲染。
 *
 * <p>字形逐字节来自 ROM CHR（见 {@link NesTiles}），不是手绘近似。
 * 映射关系是 {@code tile = 字符 - 48}，由三处独立证据交叉确认：
 * <ul>
 *   <li>tile 0–9 的字形逐行吻合 {@code 0}–{@code 9}；</li>
 *   <li>tile 17–42 连续吻合 {@code A}–{@code Z}（26 个字母一个不差）；</li>
 *   <li>ROM 自带的 nametable 流用 {@code '@'}(0x40) 作空格，
 *       按此映射指向 tile 16，而 tile 16 确实是全空 tile。</li>
 * </ul>
 *
 * <p><b>只放行 {@code '}'}、{@code 0-9}、{@code A-Z}。</b>
 * ROM 自带的文本流（见 {@code docs/06-rom-findings.md}）用
 * {@code ":UP"} 表示 {@code 1UP}、{@code ";UP"} 表示 {@code 2UP}，
 * 说明 {@code :;<=>?} 在 CHR 里是数字 1–6 的**另一套配色副本**（色槽 1），
 * 并不是标点。所以 {@code tile = ASCII - 48} 对整段 0x30–0x7E 都成立，
 * 但本作的 HUD 需要的是真正的冒号，照搬会画成数字 1——故显式拒绘。
 * 中文、{@code +}、{@code ←} 等 CHR 中不存在，由调用方回退 AWT 字体。
 *
 * <p><b>着色取「非 0 即墨」</b>而不是判断具体色槽：数字用色槽 2、字母用色槽 1，
 * 两套平面并不一致。硬编码 {@code index == 3} 会让 HUD 整片隐形。
 */
public final class NesFont {

    /** 一个字模 tile 的边长（逻辑像素）。 */
    public static final int GLYPH = 8;

    /** 字符间距，原版 nametable 每字符占一格，无额外间隙。 */
    public static final int TRACKING = 0;

    /**
     * 空格 tile。ROM 的 nametable 流用 {@code '@'}(0x40) 表示空格，
     * 按 {@code -48} 映射即得 16，而 tile 16 是空 tile——两者互证。
     */
    public static final int BLANK_TILE = 16;

    /**
     * 连字符 tile。ROM 文本流写作 {@code "HI[SCORE"}（0x5B 按 {@code -48} 即 43），
     * 而 tile 43 的图形正是一道居中的横杠——故原版标签是 {@code HI-SCORE}，
     * 本项目此前用的 {@code HIGH SCORE} 与之不符。
     */
    public static final int HYPHEN_TILE = 43;

    private NesFont() { }

    /** 该字符是否有 ROM 字模。 */
    public static boolean supports(char c) {
        if (c == ' ') return true;
        if (c == '-') return true;
        if (c >= '0' && c <= '9') return true;
        if (c >= 'A' && c <= 'Z') return true;
        return false;
    }

    /** 整串是否都能用 ROM 字模绘制（空串按支持处理，由调用方自行决定）。 */
    public static boolean supports(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!supports(s.charAt(i))) return false;
        }
        return true;
    }

    /** 该字符对应的 CHR tile 号；不支持则返回 -1。 */
    public static int tileFor(char c) {
        if (c == ' ') return BLANK_TILE;   // 32-48 是负数，不能走通用映射
        // 连字符是 ROM 文本流里唯一有直接证据的标点：原串写作 "HI[SCORE"，
        // 即 0x5B - 0x30 = tile 43，而 tile 43 的图形正是一道横杠（assets 取证）。
        if (c == '-') return HYPHEN_TILE;
        return supports(c) ? c - 48 : -1;
    }

    /** 整串宽度（逻辑像素）；不支持则返回 -1。 */
    public static int width(String s) {
        return supports(s) ? s.length() * (GLYPH + TRACKING) : -1;
    }

    /**
     * 以 (x, top) 为左上角绘制字符串，返回下一个可写位置。
     *
     * <p>不做抗锯齿也不做缩放：每个 CHR 像素就是一条 1×1 逻辑像素，
     * 外层 {@code Graphics2D} 的 scale 变换会把它放大成整数块，保持硬边。
     *
     * @param color 墨色；色槽 1 与 2 在此统一按非透明处理
     */
    public static int draw(Graphics2D g, String s, int x, int top, Color color) {
        if (!supports(s)) return x;
        Color old = g.getColor();
        g.setColor(color);
        int pen = x;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int tile = tileFor(c);
            if (tile >= 0 && tile < NesTiles.TILE_COUNT) {
                for (int y = 0; y < GLYPH; y++) {
                    for (int px = 0; px < GLYPH; px++) {
                        if (NesTiles.indexAt(tile, px, y) != 0) {
                            g.fillRect(pen + px, top + y, 1, 1);
                        }
                    }
                }
            }
            pen += GLYPH + TRACKING;
        }
        g.setColor(old);
        return pen;
    }

    /** 居中绘制，返回左边界（便于自检与叠层对齐）。 */
    public static int drawCentered(Graphics2D g, String s, int cx, int top, Color color) {
        int w = width(s);
        if (w < 0) return cx;
        int left = cx - w / 2;
        draw(g, s, left, top, color);
        return left;
    }
}
