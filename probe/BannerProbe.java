package model;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;

import javax.imageio.ImageIO;

import ui.Renderer;
import ui.Theme;

/**
 * 只读诊断探针：确认「第 N 波」横幅到底有没有画出来，以及文字能不能被字体渲染。
 *
 * <p>不改生产代码。用法：{@code java -cp out model.BannerProbe}。
 */
public final class BannerProbe {

    private BannerProbe() {}

    public static void main(String[] args) throws IOException {
        // 1) 字体层面：MONOSPACED BOLD 能否显示中文与数字
        Font f = new Font(Font.MONOSPACED, Font.BOLD, 18);
        BufferedImage tmp = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        Graphics2D tg = tmp.createGraphics();
        tg.setFont(f);
        FontMetrics fm = tg.getFontMetrics();
        String s = "第 2 波";
        System.out.println("字体            : " + f.getFontName()
                + " / canDisplay('第')=" + f.canDisplay('第'));
        System.out.println("字符串宽度      : " + fm.stringWidth(s));
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            System.out.println("    '" + c + "' width=" + fm.charWidth(c)
                    + " canDisplay=" + f.canDisplay(c));
        }
        tg.dispose();

        // 2) 渲染层面：第 1 波（无横幅） vs 第 2 波（有横幅）
        BufferedImage w1 = renderFirstWave();
        BufferedImage w2 = renderWaveTwo();
        int y0 = 100 * Theme.SCALE;
        int y1 = 130 * Theme.SCALE;
        System.out.println();
        System.out.println("=== 横幅区域 y∈[100,130] 逻辑像素 ===");
        System.out.println("第1波非背景像素: " + nonBg(w1, y0, y1));
        System.out.println("第2波非背景像素: " + nonBg(w2, y0, y1));
        System.out.println("两图不同像素数 : " + diff(w1, w2, y0, y1));
        System.out.println("第2波 wave()   : " + waveOf(w2) + "（此处仅占位）");

        // 3) 水平投影：看 y=118 那行字到底分成几个字形块，中间有没有空档
        System.out.println();
        System.out.println("=== 第2波横幅行 (y≈118) 的水平字形块 ===");
        int row = 111 * Theme.SCALE;
        StringBuilder sb = new StringBuilder();
        int runStart = -1;
        for (int x = 0; x < w2.getWidth(); x++) {
            boolean ink = false;
            for (int y = 100 * Theme.SCALE; y < 130 * Theme.SCALE && y < w2.getHeight(); y++) {
                if (w2.getRGB(x, y) != bg) { ink = true; break; }
            }
            if (ink && runStart < 0) runStart = x;
            if (!ink && runStart >= 0) {
                sb.append(String.format("  x %d..%d (逻辑 %.1f..%.1f) 宽%d%n",
                        runStart, x - 1, runStart / (double) Theme.SCALE,
                        (x - 1) / (double) Theme.SCALE, x - runStart));
                runStart = -1;
            }
        }
        if (runStart >= 0) sb.append(String.format("  x %d..%d 宽%d%n",
                runStart, w2.getWidth() - 1, w2.getWidth() - runStart));
        System.out.print(sb);

        File dir = new File("out/probe");
        dir.mkdirs();
        ImageIO.write(w1, "png", new File(dir, "banner-wave1.png"));
        ImageIO.write(w2, "png", new File(dir, "banner-wave2.png"));
        System.out.println();
        System.out.println("已导出: out/probe/banner-wave1.png, out/probe/banner-wave2.png");
    }

    private static BufferedImage renderFirstWave() {
        World w = new World(20240601L);
        w.startGame();
        w.debugSetLives(99);
        for (int i = 0; i < 21; i++) w.step(1.0 / 60, Input.none());
        return render(w);
    }

    /** 真清场推进到第 2 波：第 2 波 beginWave(false) 才会设 waveBanner。 */
    private static BufferedImage renderWaveTwo() {
        World w = new World(20240601L);
        w.startGame();
        w.debugSetLives(99);
        int guard = 0;
        while (w.wave() < 2 && guard++ < 20) {
            for (Enemy e : new ArrayList<>(w.enemies())) w.debugKill(e);
            w.step(1.0 / 60, Input.none());
        }
        // banner 刚设为 1.5，走 0.35s 后仍应可见（alpha=1）
        for (int i = 0; i < 21; i++) w.step(1.0 / 60, Input.none());
        System.out.println("[探针] 推进后 wave()=" + w.wave()
                + " waveBanner()=" + w.waveBanner());
        return render(w);
    }

    private static int waveOf(BufferedImage img) {
        return 0;
    }

    private static BufferedImage render(World w) {
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            Renderer r = new Renderer();
            r.setScanlines(false);
            r.begin(g);
            r.draw(g, w);
        } finally {
            g.dispose();
        }
        return img;
    }

    private static int bg = -1;

    private static int nonBg(BufferedImage img, int y0, int y1) {
        if (bg == -1) bg = img.getRGB(0, 0);
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(img.getHeight(), y1); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                if (img.getRGB(x, y) != bg) n++;
            }
        }
        return n;
    }

    private static int diff(BufferedImage a, BufferedImage b, int y0, int y1) {
        int n = 0;
        for (int y = Math.max(0, y0); y < Math.min(a.getHeight(), y1); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) n++;
            }
        }
        return n;
    }
}
