package ui;

import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;

import model.World;

/**
 * 程序入口：建窗口、装面板、启动主循环。
 *
 * <p>窗口尺寸由 {@link Theme#SCALE} 与逻辑分辨率共同决定，并允许用户缩放。
 * 因为缩放用的是最近邻插值（{@link Renderer#begin}），拉大只会让像素块变大，
 * 不会产生模糊，这一点和原版在 CRT 上放大是一致的。
 */
public final class GalaxianGame {

    private GalaxianGame() {}

    public static void main(String[] args) {
        // HiDPI 下关掉系统级字体缩放，避免 HUD 字号被二次放大导致版式错位
        System.setProperty("sun.java2d.uiScale", "1.0");

        SwingUtilities.invokeLater(GalaxianGame::createAndShow);
    }

    private static void createAndShow() {
        World world = new World();
        world.setHiScore(HighScoreStore.load());
        GamePanel panel = new GamePanel(world);

        JFrame f = new JFrame("大炮打蜜蜂 · Galaxian");
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        f.setContentPane(panel);

        Dimension d = new Dimension(
                model.Tuning.WORLD_W * Theme.SCALE,
                model.Tuning.WORLD_H * Theme.SCALE);
        f.getContentPane().setPreferredSize(d);
        f.pack();
        f.setResizable(true);
        f.setLocationRelativeTo(null);

        f.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                panel.stop();
            }
            @Override public void windowClosed(WindowEvent e) {
                panel.stop();
            }
        });

        // 标题态按 Esc：走正常关窗流程，确保 stop() 被调用
        panel.setOnQuit(() ->
                f.dispatchEvent(new WindowEvent(f, WindowEvent.WINDOW_CLOSING)));

        f.setVisible(true);
        panel.startGame();
        panel.requestFocusInWindow();
    }
}
