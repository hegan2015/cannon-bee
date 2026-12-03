package ui;

import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import model.World;

/** 真实（非 headless）创建窗口，验证 GUI 能起来，并把首帧抓下来存盘。 */
public final class WindowProbe {
    public static void main(String[] a) throws Exception {
        final JFrame[] holder = new JFrame[1];
        final GamePanel[] panel = new GamePanel[1];
        SwingUtilities.invokeAndWait(() -> {
            JFrame f = new JFrame("WindowProbe");
            GamePanel p = new GamePanel(new World(1L));
            f.add(p);
            f.pack();
            f.setVisible(true);
            holder[0] = f; panel[0] = p;
        });
        Thread.sleep(1200);
        boolean showing = holder[0].isShowing();
        int w = holder[0].getWidth(), h = holder[0].getHeight();
        // 抓首帧
        BufferedImage img = new BufferedImage(panel[0].getWidth(), panel[0].getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        SwingUtilities.invokeAndWait(() -> panel[0].paint(g));
        g.dispose();
        javax.imageio.ImageIO.write(img, "png", new java.io.File("out/window.png"));
        System.out.printf("窗口显示中=%s 窗口尺寸=%dx%d 画面=%dx%d%n",
            showing, w, h, img.getWidth(), img.getHeight());
        SwingUtilities.invokeLater(() -> holder[0].dispose());
        System.exit(0);
    }
}
