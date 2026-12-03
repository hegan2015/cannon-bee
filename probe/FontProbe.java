package model;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * 最小复现：纯粹用 Renderer.text() 同样的字体设置画 "第 2 波"，看字形块是否齐全。
 * 不涉及游戏世界，零干扰。用法：{@code java -Djava.awt.headless=true -cp out model.FontProbe}
 */
public final class FontProbe {

    private FontProbe() {}

    public static void main(String[] args) {
        draw("第 2 波", new Font(Font.MONOSPACED, Font.BOLD, 18), 1);
        draw("第 2 波", new Font(Font.MONOSPACED, Font.BOLD, 18), 3);
        draw("第2波", new Font(Font.MONOSPACED, Font.BOLD, 18), 1);
        draw("1234567890", new Font(Font.MONOSPACED, Font.BOLD, 18), 1);
    }

    private static void draw(String s, Font f, int scale) {
        int w = 300 * scale;
        int h = 60 * scale;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                RenderingHints.VALUE_ANTIALIAS_OFF);
        g.scale(scale, scale);
        g.setColor(Color.WHITE);
        g.setFont(f);
        g.drawString(s, 10, 30);
        g.dispose();

        // 水平投影：找字形块
        StringBuilder sb = new StringBuilder();
        int runStart = -1;
        for (int x = 0; x < w; x++) {
            boolean ink = false;
            for (int y = 0; y < h; y++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0) { ink = true; break; }
            }
            if (ink && runStart < 0) runStart = x;
            if (!ink && runStart >= 0) {
                sb.append(String.format("  x %d..%d 宽%d(逻辑 %.1f)%n",
                        runStart, x - 1, x - runStart, (x - runStart) / (double) scale));
                runStart = -1;
            }
        }
        if (runStart >= 0) {
            sb.append(String.format("  x %d..%d 宽%d%n", runStart, w - 1, w - runStart));
        }
        System.out.println("=== \"" + s + "\" scale=" + scale + " font=" + f.getFontName()
                + " 字形块 " + countRuns(img, w, h) + " 个 ===");
        System.out.print(sb);
    }

    private static int countRuns(BufferedImage img, int w, int h) {
        int runs = 0;
        boolean prev = false;
        for (int x = 0; x < w; x++) {
            boolean ink = false;
            for (int y = 0; y < h; y++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0) { ink = true; break; }
            }
            if (ink && !prev) runs++;
            prev = ink;
        }
        return runs;
    }
}
