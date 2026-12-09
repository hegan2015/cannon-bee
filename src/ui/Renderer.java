package ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;

import model.Bullet;
import model.Effect;
import model.Enemy;
import model.EnemyState;
import model.GameState;
import model.PlayerShip;
import model.Tuning;
import model.World;

/**
 * 全部绘制逻辑。只读 {@link World} 的公开状态，绝不反向修改任何规则。
 *
 * <p><b>坐标约定</b>：所有绘制都在"逻辑像素"空间进行（224×256），
 * 由 {@link #begin} 装载一个 SCALE 倍缩放变换。这样美术代码里写的坐标
 * 就是设计稿坐标，不用到处乘 SCALE，也不会因为改缩放而错位。
 *
 * <p><b>为什么要逐像素拼形状</b>：放大若干倍后如果用矢量图形（椭圆、路径）绘制，
 * 边缘会出现半透明羽化，和 FC 的硬边像素风冲突。这里统一用整数矩形拼出
 * 蜜蜂轮廓，并关掉抗锯齿，保证放大后每个像素块都是实心方块。
 */
public final class Renderer {

    private final SpriteSheet sprites = new SpriteSheet();

    /**
     * HUD 两行文字的基线：上行为标签（1UP / HI-SCORE / 2UP），下行为分数。
     *
     * <p>NES 字模高 8 逻辑像素，{@link #text} 把基线视作最后一行，
     * 故标签实际占第 16–23 行、分数占第 24–31 行，都在 {@code FORM_TOP} 以上。
     *
     * <p><b>行号来自 ROM 自己的文本布局表</b>（docs/06 §14：CHR `0x1583-0x17FD`，
     * 记录格式 `2A row col tile…`）：row 3 同时挂着 col 2 "1UP"、col 9 "HI-SCORE"、
     * col 20 "2UP"——三点同排 ⇒ 标签行就是 nametable row 3，分数在其下一行 row 4。
     * NES 可视区有顶行 −8 偏移，故 row 3 占逻辑 y 16–23（基线 24）、row 4 占 24–31。
     *
     * <p>放在这里而不是 {@link Tuning}：那是规则常量的家（碰撞、速度、计分），
     * 而这两个数纯粹是版式，只影响绘制。两者都必须 &lt; {@link Tuning#FORM_TOP}，
     * 否则会压到编队最上排——和 {@code UiSelfTest.hudDoesNotOverlapFormation} 是同一个约束。
     */
    private static final int HUD_LABEL_Y = 24;
    private static final int HUD_SCORE_Y = 32;

    /**
     * 是否叠加 CRT 扫描线。
     *
     * <p><b>为什么默认关闭</b>：{@code UiSelfTest} 用的是像素级断言（例如
     * "玩家炮台颜色命中 &gt; 20 像素"）。扫描线会把（约）三分之一的物理行压暗，
     * 让这些断言的结果依赖于开关，测试就失去了"守护版式"的意义。
     * 因此默认关，由真正要显示的 {@code GamePanel} / 截图工具显式打开。
     */
    private boolean scanlines = false;

    public void setScanlines(boolean on) {
        this.scanlines = on;
    }

    public boolean scanlinesEnabled() {
        return scanlines;
    }

    // ---------------------------------------------------------------- F1 调试叠层

    private boolean debug = false;
    private double fps = 0;

    public void setDebug(boolean on) {
        this.debug = on;
    }

    public boolean isDebug() {
        return debug;
    }

    public void setFps(double v) {
        this.fps = v;
    }

    /** 建立绘制坐标系：把逻辑像素放大成物理像素。 */
    public void begin(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.scale(Theme.SCALE, Theme.SCALE);
    }

    /** 画一帧。HUD 与原版一样与战场同屏，画在顶部空白带。 */
    public void draw(Graphics2D g, World w) {
        g.setColor(Theme.BG);
        g.fillRect(0, 0, Tuning.WORLD_W, Tuning.WORLD_H);

        drawStars(g, w.globalTime());
        drawEffects(g, w.effects());
        drawEnemyBullets(g, w.enemyBullets());
        drawEnemies(g, w.enemies(), w.globalTime());
        drawPlayerBullet(g, w.player());
        drawPlayer(g, w.player(), w);
        drawHud(g, w);

        if (w.state() == GameState.TITLE) drawTitle(g, w);
        else if (w.state() == GameState.GAME_OVER) drawGameOver(g, w);
        else if (w.state() == GameState.PAUSED) drawPause(g);
        else if (w.waveBanner() > 0) drawWaveBanner(g, w);

        // 扫描线最后叠加：它必须在所有内容之上，且画在物理像素空间
        if (scanlines) drawScanlines(g, w);

        // F1 调试叠层永远最上层，且不参与任何游戏状态
        if (debug) drawDebug(g, w);
    }

    /**
     * CRT 扫描线。
     *
     * <p><b>为什么要在物理像素空间画</b>：{@link #begin} 已经把坐标系放大
     * SCALE 倍。如果在这个坐标系里画 1px 的线，经过缩放后会变成 SCALE px 宽，
     * 直接压掉整行逻辑像素（视觉上是"字幕条"而不是"扫描线"）。
     * 所以这里先把变换重置回物理坐标，再每隔 {@link Theme#SCALE} 个物理像素
     * 画 1 物理像素高的暗线——这才是显像管"每一行像素间有道缝"的样子。
     *
     * <p>用极低不透明度的纯黑叠加（alpha≈60），只压暗约 1/3 行、且幅度很小，
     * 不影响辨认敌机与子弹，只是把纯色块之间"黏连"的感觉去掉。
     */
    private void drawScanlines(Graphics2D g, World w) {
        java.awt.geom.AffineTransform saved = g.getTransform();
        // 复位到未缩放的物理坐标
        g.setTransform(new java.awt.geom.AffineTransform());
        int physW = Tuning.WORLD_W * Theme.SCALE;
        int physH = Tuning.WORLD_H * Theme.SCALE;
        g.setColor(new Color(0, 0, 0, 60));
        for (int y = 0; y < physH; y += Theme.SCALE) {
            g.fillRect(0, y + Theme.SCALE - 1, physW, 1);
        }
        g.setTransform(saved);
    }

    /**
     * F1 调试叠层（需求 §5 可观测性）：FPS / 实体数 / 状态 / 敌我剩余。
     *
     * <p>画在左上角、用最暗的底色加半透明底衬，避免压住 HUD 的分数与波次。
     * 只读 {@link World} 的公开查询方法，绝不改动任何游戏状态。
     */
    private void drawDebug(Graphics2D g, World w) {
        int entities = w.enemies().size() + w.enemyBullets().size() + w.effects().size();
        String[] lines = {
                "FPS " + (int) Math.round(fps),
                "ENT " + entities,
                "ST  " + w.state().name(),
                "ALV " + w.aliveCount(),
                "WAVE " + w.wave(),
                "LIFE " + w.lives(),
        };
        int pad = 3;
        int lineH = Theme.FONT_LABEL + 2;
        int boxW = 0;
        for (String s : lines) boxW = Math.max(boxW, width(g, s, Theme.FONT_LABEL));
        boxW += pad * 2;
        int boxH = lineH * lines.length + pad * 2;

        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(2, 36, boxW, boxH);
        g.setColor(new Color(0x50, 0xFF, 0x90));
        for (int i = 0; i < lines.length; i++) {
            text(g, lines[i], 2 + pad, 36 + pad + lineH * (i + 1) - 2, Theme.FONT_LABEL, false);
        }
    }

    // ---------------------------------------------------------------- HUD

    /**
     * 顶部 HUD：1UP / HI-SCORE / 2UP 三段式；左下角命数。
     *
     * <p><b>标签用词以 NES ROM 为准</b>：CHR 内嵌文本流写作 {@code "HI[SCORE"}，
     * 0x5B 按 tile=ASCII-48 指向 tile 43（一道横杠），故是 {@code HI-SCORE}
     * 而非 {@code HIGH SCORE}（docs/06-rom-findings.md §4）。
     *
     * <p><b>三段式版式现在有 NES ROM 铁证</b>（docs/06-rom-findings.md §14：CHR
     * `0x1583-0x17FD` 的文本布局表，记录 `2A row col tile…`）：row 3 同时挂着
     * col 2 "1UP"、col 9 "HI-SCORE"、col 20 "2UP" ⇒ 三标签同一行、左中右排布，
     * 分数在下一行 row 4。因此本文件只按 NES 的 row 3/row 4 定位，不再引用街机版。
     *
     * <p>街机版依据已废弃为「仅作旁证」：probe-galaxian.asm:913-923 / :2256-225D
     * 也给出 1UP 左、HI-SCORE 中、2UP 右且标签在分数之上，但街机是角色 RAM 行 24–28，
     * 与 NES nametable 行号无对应关系，故不作为坐标来源。
     *
     * <p>原版 HUD 没有任何波次数字，这里也不显示：波次只在开局过场用大字提示一次。
     *
     * <p>文字全部在逻辑空间绘制，放大窗口时与战场同比缩放。
     * 顶部 0–34 逻辑像素是编队落地前的留白，正好用来放 HUD，不遮挡任何敌机。
     */
    private void drawHud(Graphics2D g, World w) {
        boolean two = w.twoPlayer();
        // 原版只让「当前玩家」的 1UP/2UP 闪（:20AC-20D8）；单人固定是 1UP 在闪。
        boolean labelOn = labelVisible(w);

        drawPlayerHud(g, w, 0, false, two, labelOn);
        if (two) {
            drawPlayerHud(g, w, 1, true, two, labelOn);
        }
        drawHiScore(g, w);

        // 命数：左下角画小炮台图标。
        // 最多画 8 个图标，超出的用 "+N" 补足——lives 通过奖励命可以无限增长，
        // 之前写死 Math.min(lives, 6) 且不提示，攒到第 7 条时显示就和实际对不上。
        g.setColor(Theme.PLAYER);
        int icons = Math.min(w.lives(), 8);
        for (int i = 0; i < icons; i++) {
            sprites.drawCannonIcon(g, 8 + i * 14, Tuning.WORLD_H - 8);
        }
        if (w.lives() > icons) {
            g.setColor(Theme.TEXT_DIM);
            text(g, "+" + (w.lives() - icons), 8 + icons * 14 - 4,
                    Tuning.WORLD_H - 4, Theme.FONT_LABEL, false);
        }
    }

    /**
     * 画一位玩家的 "1UP"/"2UP" 标签与其分数。
     *
     * @param p     0 = 1UP，1 = 2UP
     * @param right true 表示右对齐到屏幕右边（2UP）
     */
    private void drawPlayerHud(Graphics2D g, World w, int p, boolean right,
                               boolean two, boolean labelOn) {
        String label = (p + 1) + "UP";
        // 双人时只闪当前玩家那一个标签，另一位常显；单人时 1UP 闪（原版 :20AC-20D8）。
        boolean blink = two ? w.activePlayer() == p : p == 0;
        if (!blink || labelOn) {
            g.setColor(Theme.TEXT);
            int lw = width(g, label, Theme.FONT_LABEL);
            text(g, label, right ? Tuning.WORLD_W - 4 - lw : 4, HUD_LABEL_Y,
                    Theme.FONT_LABEL, false);
        }
        // 分数不参与闪烁：原版只抹三个标签字符（:20B9-20BF）。
        g.setColor(Theme.TEXT);
        String sc = scoreText(w.scoreOf(p));
        int sw = width(g, sc, Theme.FONT_HEAD);
        text(g, sc, right ? Tuning.WORLD_W - 4 - sw : 4, HUD_SCORE_Y,
                Theme.FONT_HEAD, false);
    }

    /** 最高的那个分数：本局任一玩家破纪录时数码要跟着涨（docs 04 §HUD）。 */
    private void drawHiScore(Graphics2D g, World w) {
        g.setColor(Theme.TEXT);
        // 原版标签是 "HI-SCORE" 而非 "HIGH SCORE"：ROM 文本流写作 "HI[SCORE"，
        // 0x5B 按 tile=ASCII-48 指向 tile 43，而 tile 43 的图形就是一道横杠（docs 06）。
        text(g, "HI-SCORE", Tuning.WORLD_W / 2, HUD_LABEL_Y, Theme.FONT_LABEL, true);
        g.setColor(Theme.ACCENT);
        int hi = Math.max(w.hiScore(), Math.max(w.scoreOf(0), w.scoreOf(1)));
        text(g, scoreText(hi), Tuning.WORLD_W / 2, HUD_SCORE_Y, Theme.FONT_HEAD, true);
    }

    /**
     * 标签这一帧是否可见（原版 1UP/2UP 的闪烁相位）。
     *
     * <p>probe-galaxian.asm:20B5 只看 {@code TIMING_VARIABLE} 的 bit 4：该变量每帧减一，
     * 于是 16 帧亮、16 帧灭，周期 32 帧（60Hz 下约 0.53 秒）。
     * 原版仅在 {@code IS_GAME_IN_PLAY} 时允许闪（:209C-20A5），所以标题/结束画面常显。
     */
    private static boolean labelVisible(World w) {
        GameState st = w.state();
        if (st == GameState.TITLE || st == GameState.GAME_OVER) return true;
        int frames = (int) Math.round(w.globalTime() * 60);
        return ((frames >> 4) & 1) == 0;
    }

    /** 分数至少两位（原版 PLOT_SCORE_CHARACTERS 也只跳过 4 个前导零，:2267）。 */
    private static String scoreText(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    /**
     * 量一段文字的宽度，必须与 {@link #text} 用**同一套度量**。
     *
     * <p>右对齐是 {@code WORLD_W - 4 - width(...)} 算出来的：若 text 画 NES 点阵
     * 而这里返回 AWT 宽度，两者每字符差 2-3 像素，1UP/2UP 就会错位。
     */
    private int width(Graphics2D g, String s, int size) {
        if (NesFont.supports(s)) return NesFont.width(s);
        g.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.BOLD, size));
        return g.getFontMetrics().stringWidth(s);
    }

    // ---------------------------------------------------------------- 背景

    /**
     * 背景星点：极稀疏、静止。
     *
     * <p><b>这条与上一版相反，需要说明为什么推翻了</b>：上一版做成三层视差
     * （50 颗、随速度滚动、明暗分级），理由是"单层静止像壁纸"。但那是按
     * <b>现代重制</b>的观感做的——1979 年的街机原版背景基本是<b>全黑</b>，
     * 没有滚动星空。既然目标是尽量贴近原版，就该收敛而不是加料。
     *
     * <p>折中保留 8 颗 1px 暗点：完全纯黑会让人怀疑是不是渲染挂了，
     * 留一点点静态星尘既能确认"画面在正常绘制"，又不会喧宾夺主。
     * 不滚动（而是靠屏幕自身静止），与原版一致。
     */
    private void drawStars(Graphics2D g, double t) {
        g.setColor(Theme.STAR);
        long seed = 0x5DEECE66DL;
        for (int i = 0; i < 8; i++) {
            seed = seed * 0x5DEECE66DL + 0xB;
            int sx = (int) ((seed >>> 16) & 0xFF) % Tuning.WORLD_W;
            seed = seed * 0x5DEECE66DL + 0xB;
            int sy = (int) ((seed >>> 16) & 0xFF) % Tuning.WORLD_H;
            g.fillRect(sx, sy, 1, 1);
        }
    }

    // ---------------------------------------------------------------- 敌人

    private void drawEnemies(Graphics2D g, List<Enemy> enemies, double globalTime) {
        // 全局扇翅相位：约 6Hz 一帧（原版扇得很快）。
        // 用 globalTime 而非帧计数，保证暂停时冻结、且与逻辑步长解耦。
        int frame = ((int) (globalTime * 12)) & 1;
        for (Enemy e : enemies) {
            if (!e.isAlive()) continue;
            Color c = Theme.colorOf(e.type);
            g.setColor(c);
            // 俯冲/回归时按真实水平速度给一个像素级倾斜（见 leanOf）
            int lean = leanOf(e);
            switch (e.type) {
                // 俯冲中扇得更快、更急，视觉上和「悬停」区分开（手感线索）。
                case BLUE:   sprites.drawBee(g, e.x, e.y, 0, diveFrame(e, globalTime, frame), lean); break;
                case PURPLE: sprites.drawBee(g, e.x, e.y, 1, diveFrame(e, globalTime, frame), lean); break;
                case RED:    sprites.drawBee(g, e.x, e.y, 2, diveFrame(e, globalTime, frame), lean); break;
                case FLAGSHIP: sprites.drawFlagship(g, e.x, e.y, e, frame, lean); break;
                default: break;
            }
            // 俯冲中加一小段尾迹，帮助玩家判断它朝哪飞（手感）
            if (e.state == EnemyState.DIVING) {
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 90));
                g.fillRect((int) e.x - 1, (int) (e.y - e.h() / 2 - 3), 2, 2);
            }
        }
    }

    /**
     * 蜜蜂的扇翅帧。俯冲中切到更快的 12Hz 相位——俯冲是威胁，扇得急一点，
     * 玩家余光就能和悬停的「慢悠悠」区分开。回归中用基础相位，与编队一致。
     */
    private int diveFrame(Enemy e, double globalTime, int baseFrame) {
        if (e.state == EnemyState.DIVING) {
            return ((int) (globalTime * 24)) & 1;
        }
        return baseFrame;
    }

    /**
     * 俯冲倾斜：把水平速度翻译成 −1 / 0 / +1 的像素级倾斜。
     *
     * <p><b>为什么不用旋转</b>：整体旋转会让像素块边缘插值成灰边，
     * 直接毁掉像素风。这里的"倾斜"是让翅膀左右错位一个像素——在 224 宽的
     * 画布上已经是能看出来的姿态变化，而且每个像素仍是实心方块。
     *
     * <p>阈值 8px/s：实测俯冲横向速度极值约 17px/s（见 A23），阈值取 20 会让
     * 绝大多数俯冲永不倾斜——特性等于没实现。取 8 只过滤掉悬停级的微小抖动。
     */
    private int leanOf(Enemy e) {
        if (e.state != EnemyState.DIVING && e.state != EnemyState.RETURNING) return 0;
        if (e.vx > 8) return 1;
        if (e.vx < -8) return -1;
        return 0;
    }

    // ---------------------------------------------------------------- 玩家

    private void drawPlayer(Graphics2D g, PlayerShip p, World w) {
        // 无敌期间闪烁：每 6 帧切换一次可见性
        if (w.isInvulnerable() && ((int) (w.globalTime() * 12) & 1) == 1) return;

        g.setColor(Theme.PLAYER);
        sprites.drawCannon(g, p.x, p.y);
    }

    private void drawPlayerBullet(Graphics2D g, PlayerShip p) {
        if (p.bullet == null) return;
        g.setColor(Theme.PLAYER_BULLET);
        sprites.drawPlayerBullet(g, p.bullet.x, p.bullet.y);
    }

    private void drawEnemyBullets(Graphics2D g, List<Bullet> bullets) {
        g.setColor(Theme.ENEMY_BULLET);
        for (Bullet b : bullets) sprites.drawEnemyBullet(g, b.x, b.y);
    }

    // ---------------------------------------------------------------- 粒子

    private void drawEffects(Graphics2D g, List<Effect> effects) {
        for (Effect e : effects) {
            // 用各自的初始寿命归一化：玩家爆炸寿命更长，若仍按 EFFECT_LIFE 算，
            // 全程 alpha 会被截到 1，看不出衰减。
            double frac = e.maxLife > 0 ? Math.max(0, Math.min(1, e.life / e.maxLife)) : 0;
            int alpha = (int) (255 * frac);
            Color c = Theme.explosion(e.color);
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha));
            // 粒子随生命衰减收缩，爆炸才有"散开再熄灭"的层次，而不是方块突然消失
            int sz = Math.max(1, (int) Math.round(e.size * (0.4 + 0.6 * frac)));
            g.fillRect((int) e.x, (int) e.y, sz, sz);
        }
    }

    // ---------------------------------------------------------------- 覆盖层

    private void drawTitle(Graphics2D g, World w) {
        g.setColor(Theme.TEXT);
        text(g, "大炮打蜜蜂", Tuning.WORLD_W / 2, 70, Theme.FONT_TITLE, true);
        g.setColor(Theme.TEXT_DIM);
        text(g, "GALAXIAN", Tuning.WORLD_W / 2, 92, Theme.FONT_BODY, true);

        g.setColor(Theme.TEXT);
        text(g, "← →  移动", Tuning.WORLD_W / 2, 148, Theme.FONT_BODY, true);
        text(g, "空格  开火", Tuning.WORLD_W / 2, 164, Theme.FONT_BODY, true);

        g.setColor(Theme.TEXT_DIM);
        text(g, "双人：2P 用 A D 移动 / J 开火", Tuning.WORLD_W / 2, 184,
                Theme.FONT_LABEL, true);

        // 闪烁提示
        if (((int) (w.globalTime() * 2) & 1) == 0) {
            g.setColor(Theme.ACCENT);
            text(g, "Enter 单人   2 双人", Tuning.WORLD_W / 2, 208, Theme.FONT_BODY, true);
        }
    }

    private void drawPause(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(0, 0, Tuning.WORLD_W, Tuning.WORLD_H);
        g.setColor(Theme.TEXT);
        text(g, "暂停", Tuning.WORLD_W / 2, Tuning.WORLD_H / 2, Theme.FONT_TITLE, true);
        g.setColor(Theme.TEXT_DIM);
        text(g, "按 P 继续", Tuning.WORLD_W / 2, Tuning.WORLD_H / 2 + 22, Theme.FONT_LABEL, true);
    }

    private void drawGameOver(Graphics2D g, World w) {
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, Tuning.WORLD_W, Tuning.WORLD_H);
        g.setColor(Theme.ENEMY_BULLET);
        text(g, "GAME OVER", Tuning.WORLD_W / 2, 100, Theme.FONT_TITLE, true);
        g.setColor(Theme.TEXT);
        if (w.twoPlayer()) {
            // 双人局结束要把两人分数都摊开：只显示"当前玩家"的分数，
            // 另一人这一局打了多少就再也没机会看到了。
            text(g, "1P " + w.scoreOf(0) + "    2P " + w.scoreOf(1),
                    Tuning.WORLD_W / 2, 130, Theme.FONT_BODY, true);
        } else {
            text(g, "得分 " + w.score(), Tuning.WORLD_W / 2, 130, Theme.FONT_BODY, true);
        }
        if (((int) (w.globalTime() * 2) & 1) == 0) {
            g.setColor(Theme.ACCENT);
            text(g, "Enter 单人   2 双人", Tuning.WORLD_W / 2, 170, Theme.FONT_BODY, true);
        }
    }

    private void drawWaveBanner(Graphics2D g, World w) {
        int a = (int) (255 * Math.min(1, w.waveBanner()));
        g.setColor(new Color(Theme.ACCENT.getRed(), Theme.ACCENT.getGreen(),
                Theme.ACCENT.getBlue(), a));
        text(g, "第 " + w.wave() + " 波", Tuning.WORLD_W / 2, 118, Theme.FONT_TITLE, true);
    }

    // ---------------------------------------------------------------- 文字

    /**
     * 文字绘制。
     *
     * <p>原版是点阵字，这里用等宽字体近似。因为逻辑坐标系是 224 宽，
     * Java2D 的字体在 scale 变换下会被放大 —— 为避免模糊，字号取逻辑像素值，
     * 由外层 scale 放大，并关闭抗锯齿。
     */
    private void text(Graphics2D g, String s, int cx, int y, int size, boolean center) {
        // CHR 里有字模的串（空格 / 0-9 / A-Z）一律画原始点阵，这才是原版 HUD 的样子；
        // 其余（中文、'+'、'←'）ROM 里根本没有，只能退回 AWT 等宽字体近似。
        if (NesFont.supports(s)) {
            // 基线对齐：8 高字模的最后一行视作基线，故顶边 = y - GLYPH。
            NesFont.draw(g, s, center ? cx - NesFont.width(s) / 2 : cx,
                    y - NesFont.GLYPH, g.getColor());
            return;
        }
        g.setFont(new java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.BOLD, size));
        int w = g.getFontMetrics().stringWidth(s);
        g.drawString(s, center ? cx - w / 2 : cx, y);
    }
}
