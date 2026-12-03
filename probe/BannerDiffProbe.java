package model;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.ArrayList;
import ui.Renderer;
import ui.Theme;

/**
 * 只读诊断探针：判定「第 N 波」横幅到底画没画、数字有没有缺。
 *
 * <p>做法：对<b>同一个 World 实例、同一时刻</b>渲染两次，只把 {@code waveBanner}
 * 反射置 0 再渲染一次，两帧逐像素相减。相同的敌人/子弹/玩家在两帧里完全一致，
 * 差分结果就只剩横幅本身的像素——这样编队精灵不会污染测量。
 *
 * <p>不改任何生产代码，只在探针里临时改一个私有字段并在结束时恢复。
 */
public final class BannerDiffProbe {

    private BannerDiffProbe() {}

    public static void main(String[] args) throws Exception {
        World w = new World(20240501L);
        w.startGame();
        w.debugSetLives(99);

        // 真实推进到第 2 波：清空编队 → updateWave 自动 wave++ 并 beginWave(false)
        while (w.wave() < 2) {
            for (Enemy e : new ArrayList<>(w.enemies())) w.debugKill(e);
            w.step(1.0 / 60, Input.none());
        }
        // 让横幅从 1.5s 走掉一点，模拟玩家真实看到的那一刻
        for (int i = 0; i < 21; i++) w.step(1.0 / 60, Input.none());

        Field f = World.class.getDeclaredField("waveBanner");
        f.setAccessible(true);
        double banner = f.getDouble(w);
        System.out.println("wave()=" + w.wave() + " waveBanner()=" + w.waveBanner());

        BufferedImage withBanner = render(w);

        f.setDouble(w, 0);
        BufferedImage without;
        try {
            without = render(w);
        } finally {
            f.setDouble(w, banner);   // 恢复，保持探针无副作用
        }

        int scale = Theme.SCALE;
        int w0 = withBanner.getWidth();
        int h0 = withBanner.getHeight();

        int total = 0;
        int minY = Integer.MAX_VALUE, maxY = -1;
        int minX = Integer.MAX_VALUE, maxX = -1;
        int[] colHit = new int[w0];
        for (int y = 0; y < h0; y++) {
            for (int x = 0; x < w0; x++) {
                if (withBanner.getRGB(x, y) != without.getRGB(x, y)) {
                    total++;
                    colHit[x]++;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                }
            }
        }

        System.out.println("\n=== 横幅差分（仅横幅像素，敌人已抵消）===");
        System.out.println("差异像素总数: " + total);
        if (total == 0) {
            System.out.println(">> 横幅一个像素都没画出来！");
            return;
        }
        System.out.println("物理包围盒 : x " + minX + ".." + maxX + "  y " + minY + ".." + maxY);
        System.out.println("逻辑包围盒 : x " + minX / (double) scale + ".." + maxX / (double) scale
                + "  y " + minY / (double) scale + ".." + maxY / (double) scale);

        // 按列分组，找出字形块
        java.util.List<int[]> blocks = new java.util.ArrayList<>();
        int start = -1;
        for (int x = 0; x < w0; x++) {
            if (colHit[x] > 0) {
                if (start < 0) start = x;
            } else if (start >= 0) {
                blocks.add(new int[]{start, x - 1});
                start = -1;
            }
        }
        if (start >= 0) blocks.add(new int[]{start, w0 - 1});

        System.out.println("\n字形块 " + blocks.size() + " 个:");
        for (int[] b : blocks) {
            System.out.println("  x " + b[0] + ".." + b[1]
                    + "  宽" + (b[1] - b[0] + 1)
                    + "  (逻辑 " + fmt(b[0] / (double) scale) + ".."
                    + fmt((b[1] + 1) / (double) scale) + ")");
        }
        System.out.println("\n预期: 「第」+「2」+「波」= 3 个块，居中于逻辑 x="
                + (Tuning.WORLD_W / 2));
    }

    private static String fmt(double v) {
        return String.format("%.1f", v);
    }

    private static BufferedImage render(World w) {
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            Renderer r = new Renderer();
            r.setScanlines(false);   // 关扫描线，避免它干扰差分
            r.begin(g);
            r.draw(g, w);
        } finally {
            g.dispose();
        }
        return img;
    }
}
