package ui;

import java.awt.Color;
import java.awt.Graphics2D;

import model.Enemy;

/**
 * 像素图形集：用整数矩形拼出所有游戏图形。
 *
 * <p><b>为什么不用矢量图/图片</b>：FC 时代的图形是硬边像素块，放大后应当保持
 * 方块边缘。用椭圆或 PNG 缩放都会引入半透明羽化，和像素风冲突。
 * 这里全部用 {@code fillRect} 拼形状，且坐标全部取整，保证放大后每个块都是实心方。
 *
 * <p>坐标参数都是"中心点"，形状围绕中心拼装，方便与内核的 AABB 对齐。
 */
public final class SpriteSheet {

    /**
     * 蜜蜂：三种配色变体用 variant 区分轮廓细节（0 蓝 / 1 紫 / 2 红）。
     *
     * <p><b>为什么要有 frame</b>：原版蜜蜂是两帧扇翅动画。全静态的编队看着像
     * 贴图，四十六只一动不动地悬停，是「这游戏没做完」最直观的信号。
     *
     * <p>两帧只在<b>翅膀的垂直位置与张开宽度</b>上不同，机身/触角/信号灯完全不变：
     * <ul>
     *   <li>frame 0「收翅」：翅膀贴住机身、略窄，位于机身上半部；</li>
     *   <li>frame 1「展翅」：翅膀向外张开、下移到机身下半部。</li>
     * </ul>
     * 位移 3px（逻辑像素），放大 3 倍后是 9 物理像素的行程，一眼能看出在扇。
     *
     * <p><b>刻意不加新的绘制边界</b>：两帧的横向/纵向极值与原始静态图形完全一致
     * （x-4 / x+2 起、y-2 / y+3 止），因此不会让蜜蜂「长出画框」，
     * 也不会破坏 {@code UiSelfTest} 对 HUD 区不出现敌机色的断言。
     */
    public void drawBee(Graphics2D g, double cx, double cy, int variant, int frame) {
        drawBee(g, cx, cy, variant, frame, 0);
    }

    /**
     * 带倾斜的蜜蜂。
     *
     * @param lean −1 左倾 / 0 正立 / +1 右倾。倾斜通过让翅膀另一侧下沉
     *             1 个像素实现：右倾时左翅下移、右翅上移，看起来像"朝着
     *             行进方向压过去"。绝不旋转图元，保持硬边像素。
     */
    public void drawBee(Graphics2D g, double cx, double cy, int variant, int frame, int lean) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        // 身体：3 宽 × 5 高的竖条
        g.fillRect(x - 1, y - 2, 3, 5);
        int lDy = lean > 0 ? 1 : 0;    // 右倾：左翅下沉
        int rDy = lean < 0 ? 1 : 0;    // 左倾：右翅下沉
        if (frame == 0) {
            // 收翅：贴机身、窄 1px、位置偏上
            g.fillRect(x - 3, y - 2 + lDy, 2, 2);
            g.fillRect(x + 2, y - 2 + rDy, 2, 2);
        } else {
            // 展翅：外张、满宽、下沉到机身下半部
            g.fillRect(x - 4, y + 1 + lDy, 3, 2);
            g.fillRect(x + 2, y + 1 + rDy, 3, 2);
        }
        // 头部信号灯：红蜂更醒目
        if (variant == 2) g.fillRect(x - 1, y + 3, 3, 1);
        // 触角
        g.fillRect(x - 2, y - 3, 1, 1);
        g.fillRect(x + 2, y - 3, 1, 1);
    }

    /**
     * 旗舰：比蜜蜂大一圈，带明显核心。
     *
     * <p>护卫还在时把核心画成实心，护卫被打光后改空心——
     * 让玩家能一眼看出"现在打它值 800 分"，这是原版的核心爽点之一。
     */
    public void drawFlagship(Graphics2D g, double cx, double cy, Enemy flag, int frame) {
        drawFlagship(g, cx, cy, flag, frame, 0);
    }

    /** 带倾斜的旗舰：两侧外翼错位 1px，表达俯冲朝向（同 {@link #drawBee}）。 */
    public void drawFlagship(Graphics2D g, double cx, double cy, Enemy flag,
                             int frame, int lean) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        // 外翼：随帧在机身两侧上下浮动 2px，形成扇动感（原版旗舰也扇翅）
        int wingDy = (frame == 0) ? -1 : 1;
        int lDy = lean > 0 ? 1 : 0;
        int rDy = lean < 0 ? 1 : 0;
        g.fillRect(x - 7, y - 1 + wingDy + lDy, 3, 4);
        g.fillRect(x + 5, y - 1 + wingDy + rDy, 3, 4);
        // 主体
        g.fillRect(x - 3, y - 4, 7, 9);
        // 核心：护卫全灭后中空，提示高价值
        Color body = Theme.FLAGSHIP;
        if (flag.escorts <= 0 && flag.escortsAtDive > 0) {
            g.setColor(Theme.BG);
            g.fillRect(x - 1, y - 2, 3, 4);
            g.setColor(body);
        } else {
            g.setColor(Theme.BG);
            g.fillRect(x - 1, y - 2, 2, 2);
            g.setColor(body);
        }
        // 顶部尖角
        g.fillRect(x, y - 6, 1, 2);
    }

    /** 玩家炮台：底部中央，形似一门朝上的炮。 */
    public void drawCannon(Graphics2D g, double cx, double cy) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        // 底座
        g.fillRect(x - 7, y + 3, 15, 3);
        // 炮身
        g.fillRect(x - 3, y - 2, 7, 6);
        // 炮管
        g.fillRect(x - 1, y - 6, 3, 5);
        // 两翼
        g.fillRect(x - 7, y + 1, 3, 2);
        g.fillRect(x + 5, y + 1, 3, 2);
    }

    /** HUD 用的小炮台图标。 */
    public void drawCannonIcon(Graphics2D g, double cx, double cy) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        g.fillRect(x - 3, y + 1, 7, 2);
        g.fillRect(x - 1, y - 2, 3, 3);
    }

    /** 玩家子弹：细长亮条。 */
    public void drawPlayerBullet(Graphics2D g, double cx, double cy) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        g.fillRect(x, y - 3, 1, 6);
    }

    /** 敌人子弹：短促的亮点，必须与背景强对比。 */
    public void drawEnemyBullet(Graphics2D g, double cx, double cy) {
        int x = (int) Math.round(cx);
        int y = (int) Math.round(cy);
        g.fillRect(x, y - 2, 2, 4);
    }
}
