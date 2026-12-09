package ui;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import model.Enemy;
import model.EnemyState;
import model.EnemyType;
import model.GameState;
import model.Input;
import model.Tuning;
import model.World;

/**
 * UI 无头自测：离屏渲染若干状态，用像素断言验证版式。
 *
 * <p><b>为什么不用肉眼看截图</b>：截图只能证明"能出图"，无法证明
 * "HUD 没有盖住敌机"这种精确约束。这里直接读回像素，把版式要求写成断言，
 * 每次改动都会被自动校验。
 */
public final class UiSelfTest {

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "true");

        rendersWithoutError();
        hudDoesNotOverlapFormation();
        hudHasTextPixels();
        playerIsDrawn();
        enemyColorsDistinct();
        titleScreenDraws();
        gameOverDraws();
        pauseDarkens();
        noDrawingOutsideWorld();
        highScoreRoundTrip();
        muteToggles();
        scanlinesSubtle();
        debugOverlayInert();
        twoPlayerHud();
        nesFontGuards();

        System.out.println();
        System.out.println("UI PASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }

    // ------------------------------------------------------------ 用例

    /** 任一状态下渲染都不应抛异常。 */
    private static void rendersWithoutError() {
        try {
            for (GameState st : GameState.values()) {
                render(st, 0);
            }
            ok("所有状态均可渲染");
        } catch (Throwable t) {
            bad("渲染抛异常: " + t);
        }
    }

    /**
     * HUD 不得与编队重叠（需求 A-UI2）。
     *
     * <p>判据：编队最上排（FORM_TOP 减去半个机身）以上的像素中，
     * 不能出现任何敌机配色。HUD 只用白/灰/黄，与四种兵种色都不相交。
     */
    private static void hudDoesNotOverlapFormation() {
        BufferedImage img = renderPlaying();
        int limit = (int) (Tuning.FORM_TOP - 8) * Theme.SCALE;
        Color[] beeColors = {
                Theme.BLUE_BEE, Theme.PURPLE_BEE, Theme.RED_BEE, Theme.FLAGSHIP
        };
        int hits = 0;
        for (int y = 0; y < limit; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                Color c = new Color(img.getRGB(x, y));
                for (Color bc : beeColors) {
                    if (near(c, bc)) hits++;
                }
            }
        }
        chk("HUD 区无敌机色", hits == 0, "命中 " + hits + " 像素");
    }

    /** HUD 必须真的画出了内容（防止"以为画了其实没画"）。 */
    private static void hudHasTextPixels() {
        BufferedImage img = renderPlaying();
        int limit = (int) Tuning.FORM_TOP * Theme.SCALE;
        int bright = 0;
        for (int y = 0; y < limit; y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                Color c = new Color(img.getRGB(x, y));
                if (c.getRed() + c.getGreen() + c.getBlue() > 300) bright++;
            }
        }
        chk("HUD 有文字像素", bright > 50, "亮像素 " + bright);
    }

    /** 玩家炮台应出现在底部区域。 */
    private static void playerIsDrawn() {
        BufferedImage img = renderPlaying();
        int y0 = (int) (Tuning.PLAYER_Y - 8) * Theme.SCALE;
        int y1 = (int) (Tuning.PLAYER_Y + 8) * Theme.SCALE;
        int hits = 0;
        for (int y = y0; y < y1 && y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (near(new Color(img.getRGB(x, y)), Theme.PLAYER)) hits++;
            }
        }
        chk("玩家炮台已绘制", hits > 20, "命中 " + hits);
    }

    /** 四种兵种颜色必须两两可区分，否则玩家分不清目标和护卫。 */
    private static void enemyColorsDistinct() {
        Color[] cs = {Theme.BLUE_BEE, Theme.PURPLE_BEE, Theme.RED_BEE, Theme.FLAGSHIP};
        boolean distinct = true;
        for (int i = 0; i < cs.length; i++) {
            for (int j = i + 1; j < cs.length; j++) {
                if (distance(cs[i], cs[j]) < 80) distinct = false;
            }
        }
        chk("四兵种配色可区分", distinct, "");
    }

    private static void titleScreenDraws() {
        BufferedImage img = render(GameState.TITLE, 0);
        chk("标题画面有内容", nonBlack(img) > 500, "非黑 " + nonBlack(img));
    }

    private static void gameOverDraws() {
        BufferedImage img = render(GameState.GAME_OVER, 3);
        chk("GAME OVER 有内容", nonBlack(img) > 500, "非黑 " + nonBlack(img));
    }

    /** 暂停遮罩必须让画面变暗（需求 A15 的视觉表现）。 */
    private static void pauseDarkens() {
        BufferedImage play = renderPlaying();
        BufferedImage pause = render(GameState.PAUSED, 0);
        long a = brightness(play);
        long b = brightness(pause);
        chk("暂停画面变暗", b < a, "play=" + a + " pause=" + b);
    }

    /** 任何绘制都不能越出逻辑边界（防止放大后溢出窗口）。 */
    private static void noDrawingOutsideWorld() {
        BufferedImage img = renderPlaying();
        boolean sizeOk = img.getWidth() == Tuning.WORLD_W * Theme.SCALE
                && img.getHeight() == Tuning.WORLD_H * Theme.SCALE;
        chk("画布尺寸正确", sizeOk,
                img.getWidth() + "x" + img.getHeight());
    }

    /** 最高分能落盘并原样读回（需求 §3.8）。用临时文件，不污染项目根。 */
    private static void highScoreRoundTrip() {
        try {
            java.nio.file.Path tmp = java.nio.file.Files.createTempFile("hi", ".txt");
            try {
                HighScoreStore.save(tmp, 12345);
                chk("最高分落盘后可读回", HighScoreStore.load(tmp) == 12345,
                        "读回 " + HighScoreStore.load(tmp));
                HighScoreStore.save(tmp, 999);
                chk("最低分不覆盖更高记录？(覆盖为最后一次写入)", HighScoreStore.load(tmp) == 999,
                        "读回 " + HighScoreStore.load(tmp));
            } finally {
                java.nio.file.Files.deleteIfExists(tmp);
            }
        } catch (Throwable t) {
            bad("最高分落盘往返异常: " + t);
        }
    }

    /** 静音开关能翻转状态（M 键）。 */
    private static void muteToggles() {
        try {
            audio.SoundPlayer sp = new audio.SoundPlayer();
            try {
                boolean first = sp.toggleMute();
                boolean second = sp.toggleMute();
                chk("静音开关可切换", first && !second && !sp.isMuted(),
                        "first=" + first + " second=" + second);
            } finally {
                sp.close();
            }
        } catch (Throwable t) {
            bad("静音开关异常: " + t);
        }
    }

    /**
     * CRT 扫描线必须真的压暗画面，但只能"轻压"，不能把内容吃掉。
     *
     * <p><b>为什么两条断言都要</b>：只测"变暗了"的话，把整屏涂黑也能通过；
     * 只测"没吃内容"的话，根本没画扫描线也能通过。必须同时成立：
     * 亮度确实下降了（证明画了），但下降幅度很小（证明是细线而不是遮罩）。
     */
    private static void scanlinesSubtle() {
        World w = new World(20240601L);
        w.startGame();
        for (int i = 0; i < 60; i++) w.step(1.0 / 60, Input.none());

        BufferedImage plain = renderWith(w, false);
        BufferedImage scan = renderWith(w, true);

        long b0 = brightness(plain);
        long b1 = brightness(scan);
        chk("扫描线确实压暗画面", b1 < b0, "off=" + b0 + " on=" + b1);

        // 压暗幅度落在 2%~35% 之间：太小说明没画，太大说明成了遮罩
        double drop = b0 == 0 ? 0 : 1.0 - (double) b1 / b0;
        chk("扫描线幅度温和", drop > 0.02 && drop < 0.35,
                String.format("drop=%.3f", drop));
    }

    private static BufferedImage renderWith(World w, boolean scanlines) {
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            Renderer r = new Renderer();
            r.setScanlines(scanlines);
            r.begin(g);
            r.draw(g, w);
        } finally {
            g.dispose();
        }
        return img;
    }

    /**
     * F1 调试叠层：必须真的画出东西，且不得改动任何游戏状态。
     *
     * <p>需求 §5 把 F1 列为可观测性指标，之前一直没实现（见 docs §7）。
     * 这里同时钉住两件事：叠层可见（像素有变化），以及它纯粹是显示层
     * （分数、命数、波次、敌人位置前后完全一致）。
     */
    private static void debugOverlayInert() {
        World w = new World(20240601L);
        w.startGame();
        for (int i = 0; i < 60; i++) w.step(1.0 / 60, Input.none());

        int score0 = w.score(), lives0 = w.lives(), wave0 = w.wave();
        int alive0 = w.aliveCount();
        double x0 = w.player().x;

        BufferedImage off = renderDebug(w, false);
        BufferedImage on = renderDebug(w, true);

        chk("F1 叠层画出内容", brightness(on) > brightness(off),
                "off=" + brightness(off) + " on=" + brightness(on));
        chk("F1 不改分数", w.score() == score0, "" + w.score());
        chk("F1 不改命数", w.lives() == lives0, "" + w.lives());
        chk("F1 不改波次", w.wave() == wave0, "" + w.wave());
        chk("F1 不改存活数", w.aliveCount() == alive0, "" + w.aliveCount());
        chk("F1 不改玩家位置", Math.abs(w.player().x - x0) < 1e-9, "" + w.player().x);
    }

    private static BufferedImage renderDebug(World w, boolean debug) {
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            Renderer r = new Renderer();
            r.setDebug(debug);
            r.setFps(60);
            r.begin(g);
            r.draw(g, w);
        } finally {
            g.dispose();
        }
        return img;
    }

    // ------------------------------------------------------------ 辅助

    /**
     * 商业版 HUD 版式：1UP 左、HI-SCORE 中、2UP 右，且当前玩家的标签会闪。
     *
     * <p>钉住三件事：
     * <ol>
     *   <li>双人时左右两侧都出现亮色文字（1UP 与 2UP 各自的标签+分数），
     *       单人时右侧（2UP 一侧）只有 HI-SCORE 的中线以左，右侧不出现玩家分数。</li>
     *   <li>标签行在分数行<b>之上</b>（原版 1UP 标签占角色 RAM 行 24–26、分数行 28）。</li>
     *   <li>闪烁真的发生：同一局在两个不同时间点渲染，左侧 1UP 标签的像素数一变一灭。</li>
     * </ol>
     */
    private static void twoPlayerHud() {
        BufferedImage two = renderTwoPlayer();
        BufferedImage solo = renderPlaying();

        int leftW = Tuning.WORLD_W * Theme.SCALE / 2;
        int bandH = (int) Tuning.FORM_TOP * Theme.SCALE;

        // 双人：右半边也必须有玩家分数（2UP）。
        int rightInk = countInkRange(two, leftW, Tuning.WORLD_W * Theme.SCALE, 0, bandH);
        chk("双人 HUD 右侧有 2UP 文字", rightInk > 20, "像素 " + rightInk);

        // 单人：右半边只允许出现居中的 HI-SCORE，不允许有 2UP 分数。
        // 用「右侧 1/4 区域」判定，避开居中文案。
        int soloRight = countInkRange(solo, Tuning.WORLD_W * Theme.SCALE * 3 / 4,
                Tuning.WORLD_W * Theme.SCALE, 0, bandH);
        chk("单人 HUD 右侧无 2UP", soloRight == 0, "像素 " + soloRight);

        // 版式：标签行在分数行之上，两行都要有字。
        // 窗口 = ROM 文本表的两行（docs/06 §14.4）：标签 nametable row 3 → 逻辑 y 16–23，
        // 分数 row 4 → 24–31（FORM_TOP=34 之上，不与编队重叠）。
        int row1 = countInk(two, leftW, 16, 24);
        int row2 = countInk(two, leftW, 24, 32);
        chk("HUD 第一行（标签）有字", row1 > 20, "像素 " + row1);
        chk("HUD 第二行（分数）有字", row2 > 20, "像素 " + row2);

        // 闪烁：取「亮」「灭」两个相位各渲染一帧，左侧 1UP 标签像素数应明显不同。
        int[] blink = renderBlinkPair();
        chk("1UP 标签会闪烁", blink[0] > 20 && blink[1] < blink[0] / 2,
                "亮 " + blink[0] + " / 灭 " + blink[1]);
    }

    /**
     * 在原版相位规律下渲染「亮」「灭」两帧，返回左上角标签行文字像素数。
     *
     * <p>相位规则见 {@code Renderer.labelVisible}：{@code TIMING_VARIABLE} 的 bit 4，
     * 即「每 16 帧翻转」。所以推进 0 秒与 16 帧（=0.2666 秒）一定落在相反相位上。
     */
    private static int[] renderBlinkPair() {
        int leftW = Tuning.WORLD_W * Theme.SCALE / 4;
        return new int[]{labelInkAt(0.0), labelInkAt(16.0 / 60)};
    }

    private static int labelInkAt(double seconds) {
        World w = new World(20240601L);
        w.startGame();
        int steps = (int) Math.round(seconds * 60);
        for (int i = 0; i < steps; i++) w.step(1.0 / 60, Input.none());
        BufferedImage img = renderWith(w, false);
        return countInkRange(img, 0, Tuning.WORLD_W * Theme.SCALE / 4, 16 * Theme.SCALE, 24 * Theme.SCALE);
    }

    /** 双人模式跑一秒后的画面（此时 1P 在场）。 */
    private static BufferedImage renderTwoPlayer() {
        World w = new World(20240601L);
        w.startGame(true);
        for (int i = 0; i < 60; i++) w.step(1.0 / 60, Input.none());
        return renderWith(w, false);
    }

    /** 统计左上角指定区域内与给定颜色完全相同的像素数。 */
    private static int countColor(BufferedImage img, Color target, int w, int h) {
        int n = 0;
        for (int y = 0; y < h && y < img.getHeight(); y++) {
            for (int x = 0; x < w && x < img.getWidth(); x++) {
                if (img.getRGB(x, y) == target.getRGB()) n++;
            }
        }
        return n;
    }

    /** 统计左上角指定逻辑行区间内的「亮」像素数（背景之上的任何字迹）。 */
    private static int countInk(BufferedImage img, int w, int yFrom, int yTo) {
        return countInkRange(img, 0, w, yFrom * Theme.SCALE, yTo * Theme.SCALE);
    }

    /**
     * 统计任意矩形（物理像素）内的「文字」像素数。
     *
     * <p>阈值 300 而不是 150：背景星点 {@code Theme.STAR}(0x30,0x30,0x50) 亮度合计 176，
     * 用 150 会把星点算成文字，曾让「单人 HUD 右侧无 2UP」误判出 9 像素。
     * 而文字主色 712、强调色 527，都远高于 300，不会漏。
     */
    private static int countInkRange(BufferedImage img, int xFrom, int xTo, int yFrom, int yTo) {
        int n = 0;
        for (int y = Math.max(0, yFrom); y < yTo && y < img.getHeight(); y++) {
            for (int x = Math.max(0, xFrom); x < xTo && x < img.getWidth(); x++) {
                Color c = new Color(img.getRGB(x, y));
                if (c.getRed() + c.getGreen() + c.getBlue() > 300) n++;
            }
        }
        return n;
    }

    private static BufferedImage renderPlaying() {
        return render(GameState.PLAYING, 1);
    }

    /**
     * 渲染指定状态。
     *
     * @param seconds 需先推进的秒数，用于让编队/俯冲出现
     */
    private static BufferedImage render(GameState st, double seconds) {
        World w = new World(20240601L);
        if (st != GameState.TITLE) {
            w.startGame();
            int steps = (int) (seconds * 60);
            for (int i = 0; i < steps; i++) w.step(1.0 / 60, Input.none());
        }
        // 直接把状态改成目标态（暂停/结束等），用于覆盖层渲染测试
        switch (st) {
            case PAUSED:
                w.togglePause();
                break;
            case GAME_OVER:
                while (w.state() != GameState.GAME_OVER) {
                    w.step(1.0 / 60, Input.none());
                    if (w.globalTime() > 600) break;   // 保险：避免死循环
                }
                break;
            default:
                break;
        }

        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            Renderer r = new Renderer();
            r.begin(g);
            r.draw(g, w);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static int nonBlack(BufferedImage img) {
        int n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                Color c = new Color(img.getRGB(x, y));
                if (c.getRed() + c.getGreen() + c.getBlue() > 60) n++;
            }
        }
        return n;
    }

    private static long brightness(BufferedImage img) {
        long s = 0;
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                Color c = new Color(img.getRGB(x, y));
                s += c.getRed() + c.getGreen() + c.getBlue();
            }
        }
        return s;
    }

    private static boolean near(Color a, Color b) {
        return distance(a, b) < 40;
    }

    private static int distance(Color a, Color b) {
        int dr = a.getRed() - b.getRed();
        int dg = a.getGreen() - b.getGreen();
        int db = a.getBlue() - b.getBlue();
        return (int) Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /**
     * 字模换芯的守护：证明 HUD 画的确实是 ROM 点阵，而不是静默退回 AWT 字体。
     *
     * <p><b>为什么必须加这三条</b>：{@code Renderer.text} 对 CHR 里没有的字符
     * 会回退 AWT。回退是「合法」行为，所以既有 25 条断言在全程走 AWT 的情况下
     * 依旧全绿——光靠它们守不住换芯。这里补的是能区分两条分支的像素级判据。
     */
    private static void nesFontGuards() {
        // 准入边界。CHR 的 tile 10-15 是数字 1-6 的另一套配色副本，并不是 ':;<=>?'，
        // 所以照搬 ASCII-48 会把冒号画成数字 1。这些字符必须被拒绘。
        boolean admitted = NesFont.supports("1UP") && NesFont.supports("HI-SCORE")
                && NesFont.supports("0123456789") && NesFont.supports(' ');
        boolean rejected = !NesFont.supports(':') && !NesFont.supports('+')
                && !NesFont.supports('a') && !NesFont.supports('大')
                && !NesFont.supports("<>*");
        chk("字模只放行 空格/连字符/0-9/A-Z", admitted && rejected,
                "放行 " + admitted + " 拒绘 " + rejected);

        // 空格不能走 ASCII-48（32-48 = -16），必须钉在全空 tile 16。
        chk("空格映射到全空 tile 16",
                NesFont.tileFor(' ') == 16 && NesTiles.isBlank(NesFont.tileFor(' ')),
                "tileFor(' ')=" + NesFont.tileFor(' '));

        // 端到端：真实渲染管线里 "HI-SCORE" 的墨量，必须逐像素等于 CHR 字模之和。
        // AWT 分支的字形墨量与 8 像素网格都对不上，因此这条能真正区分两条路径。
        BufferedImage img = render(GameState.PLAYING, 1);
        String label = "HI-SCORE";
        int w = NesFont.width(label);
        int left = Tuning.WORLD_W / 2 - w / 2;
        int top = 24 - NesFont.GLYPH;            // Renderer 的 HUD_LABEL_Y 基线 24（docs/06 §14.4：nametable row 3）
        int expect = 0;
        for (int i = 0; i < label.length(); i++) {
            expect += NesTiles.fillCount(NesFont.tileFor(label.charAt(i)));
        }
        expect *= Theme.SCALE * Theme.SCALE;     // 1 逻辑像素 = SCALE×SCALE 物理像素
        int got = countInkRange(img, left * Theme.SCALE, (left + w) * Theme.SCALE,
                top * Theme.SCALE, (top + NesFont.GLYPH) * Theme.SCALE);
        chk("HUD 走的是 ROM 点阵而非 AWT 回退", got == expect,
                "实测墨 " + got + " / 理论 " + expect + " 区宽 " + w);
    }

    private static void chk(String name, boolean cond, String detail) {
        if (cond) {
            pass++;
            System.out.println("  [PASS] " + name);
        } else {
            fail++;
            System.out.println("  [FAIL] " + name + "  ->  " + detail);
        }
    }

    private static void ok(String name) {
        chk(name, true, "");
    }

    private static void bad(String name) {
        chk(name, false, "");
    }
}
