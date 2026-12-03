package model;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;

import ui.Renderer;
import ui.Theme;

/**
 * 只读诊断：单独调用 Renderer.drawWaveBanner（反射，不改生产代码），
 * 在纯色画布上画第 2 波横幅，排除敌人精灵干扰后做水平投影。
 *
 * <p>用法：{@code java -Djava.awt.headless=true -cp out model.BannerOnlyProbe}
 */
public final class BannerOnlyProbe {

    private BannerOnlyProbe() {}

    public static void main(String[] args) throws Exception {
        World w = new World(20240601L);
        w.startGame();
        w.debugSetLives(99);
        int guard = 0;
        while (w.wave() < 2 && guard++ < 20) {
            for (Enemy e : new java.util.ArrayList<>(w.enemies())) w.debugKill(e);
            w.step(1.0 / 60, Input.none());
        }
        for (int i = 0; i < 21; i++) w.step(1.0 / 60, Input.none());
        System.out.println("wave()=" + w.wave() + " waveBanner()=" + w.waveBanner());

        Renderer r = new Renderer();
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0, 0, 0));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        Method m = Renderer.class.getDeclaredMethod("drawWaveBanner",
                Graphics2D.class, World.class);
        m.setAccessible(true);
        m.invoke(r, g, w);
        g.dispose();

        System.out.println("横幅字符块（纯色底，无敌人）:");
        int runStart = -1;
        for (int x = 0; x < img.getWidth(); x++) {
            boolean ink = false;
            for (int y = 0; y < img.getHeight(); y++) {
                if ((img.getRGB(x, y) & 0xFFFFFF) != 0) { ink = true; break; }
            }
            if (ink && runStart < 0) runStart = x;
            if (!ink && runStart >= 0) {
                System.out.printf("  x %d..%d 宽%d (逻辑 %.1f..%.1f)%n",
                        runStart, x - 1, x - runStart,
                        runStart / (double) Theme.SCALE, (x - 1) / (double) Theme.SCALE);
                runStart = -1;
            }
        }
        if (runStart >= 0) {
            System.out.printf("  x %d..%d%n", runStart, img.getWidth() - 1);
        }
    }
}
