package ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;

import javax.imageio.ImageIO;

import model.Input;
import model.Tuning;
import model.World;

/**
 * 把若干关键画面导出为 PNG，供人工肉眼复核。
 *
 * <p>无头自测只能验证"约束成立"，验证不了"好不好看、像不像原版"。
 * 这个工具的存在就是为了补上那一环：导出后用图片查看器打开对照。
 */
public final class UiProbe {

    private UiProbe() {}

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        File dir = new File(args.length > 0 ? args[0] : "out/probe");
        dir.mkdirs();

        shot(dir, "01-title", 0.0, false);
        shot(dir, "02-wave-start", 0.4, false);
        shot(dir, "03-formation", 1.2, false);
        shot(dir, "04-diving", 4.0, false);
        shot(dir, "05-long", 14.0, false);
        twoPlayerShot(dir, "06-two-player", 6.0);
        System.out.println("已导出到 " + dir.getAbsolutePath());
    }

    /**
     * 双人模式截图：让 1P 真的打一会儿（移动 + 开火），
     * 这样 HUD 上看到的是真实累积的分数，而不是刻意塞进去的假值。
     */
    private static void twoPlayerShot(File dir, String name, double secs)
            throws Exception {
        World w = new World(20240601L);
        w.startGame(true);
        int steps = (int) (secs * 60);
        for (int i = 0; i < steps; i++) {
            boolean left = (i / 40) % 2 == 0;
            boolean right = !left;
            w.step(1.0 / 60, Input.of(left, right, true));
        }
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        Renderer r = new Renderer();
        r.setScanlines(true);
        r.begin(g);
        r.draw(g, w);
        g.dispose();
        ImageIO.write(img, "png", new File(dir, name + ".png"));
        System.out.println("  " + name + ".png  双人=" + w.twoPlayer()
                + " 轮到=" + (w.activePlayer() + 1) + "P"
                + " 1P=" + w.scoreOf(0) + " 2P=" + w.scoreOf(1));
    }

    private static void shot(File dir, String name, double secs, boolean dummy)
            throws Exception {
        World w = new World(20240601L);
        if (secs > 0) {
            w.startGame();
            int steps = (int) (secs * 60);
            for (int i = 0; i < steps; i++) w.step(1.0 / 60, Input.none());
        }
        BufferedImage img = new BufferedImage(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        Renderer r = new Renderer();
        // 截图要反映玩家真实看到的画面，所以开启扫描线（与 GamePanel 一致）
        r.setScanlines(true);
        r.begin(g);
        r.draw(g, w);
        g.dispose();
        ImageIO.write(img, "png", new File(dir, name + ".png"));
        System.out.println("  " + name + ".png  波次=" + w.wave()
                + " 存活=" + w.aliveCount() + " 状态=" + w.state());
    }
}
