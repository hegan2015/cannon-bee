package ui;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.ActionEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayDeque;
import java.util.Deque;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.Timer;

import audio.SoundPlayer;
import model.GameEvent;
import model.GameState;
import model.Input;
import model.Tuning;
import model.World;

/**
 * 画面与主循环。
 *
 * <p><b>固定步长</b>：逻辑固定按 1/60 秒推进（{@link #STEP}），与渲染帧率解耦。
 * 用累加器补帧：无论显示器是 60Hz 还是 120Hz，游戏速度都一致，
 * 也不会因为掉帧导致"物理漏算"（子弹穿模）。这是手感与原版一致的前提。
 *
 * <p><b>输入采集</b>：键盘事件只写入按键状态，真正的意图在 {@link #tick} 里
 * 统一转换成 {@link Input}。这样输入与逻辑时序解耦，也便于无头测试注入。
 */
public final class GamePanel extends JPanel {

    /** 逻辑步长：1/60 秒。 */
    private static final double STEP = 1.0 / 60.0;
    /** 单帧最多补算多少步：防止卡顿后"追帧"导致瞬间连续死亡。 */
    private static final int MAX_CATCHUP = 5;

    private final World world;
    private final Renderer renderer = new Renderer();
    private final SoundPlayer sound = new SoundPlayer();
    private final Timer timer;

    private boolean keyLeft, keyRight, keyFire;
    /** A/D 与 ←/→ 并行：字母键走 KeyListener，方向键走 InputMap，二者取并集。 */
    private boolean keyLeftA, keyRightD, keyFireJ, keyFireK;
    /** 已落盘的最高分，避免每帧重复写文件。 */
    private int savedHiScore;
    /** 最近按下的移动方向（-1 左 / 1 右），用于"左右同时按以最后按下为准"。 */
    private int lastMoveDir;
    /** 标题态按 Esc 时调用（由入口注入"关窗口"动作）。 */
    private Runnable onQuit;
    /** 开火用"按住即连发"，但内核单发限制会自然限速，这里只需传递意图。 */
    private long lastNano = System.nanoTime();
    private double accumulator = 0;
    /** 平滑后的帧率，仅 F1 叠层显示用。 */
    private double fps = 0;

    /** 从内核取出的音效事件队列。 */
    private final Deque<GameEvent> pendingSounds = new ArrayDeque<>();

    public GamePanel(World world) {
        this.world = world;
        setPreferredSize(new Dimension(
                Tuning.WORLD_W * Theme.SCALE,
                Tuning.WORLD_H * Theme.SCALE));
        setBackground(Theme.BG);
        setFocusable(true);

        // 真实窗口里开启 CRT 扫描线：这是原版街机显像管的观感。
        // 无头自测保持关闭（见 Renderer#scanlines 的说明），否则像素断言会被压暗干扰。
        renderer.setScanlines(true);

        installKeys();

        // 以显示屏刷新率为触发频率，逻辑推进量由累加器决定（见 tick）
        timer = new Timer(16, (ActionEvent e) -> tick());
        timer.start();
    }

    /** 开始/重开一局。 */
    public void startGame() {
        world.startGame();
        requestFocusInWindow();
    }

    /** 注入"退出"动作（标题态 Esc 触发），便于面板不直接依赖 JFrame。 */
    public void setOnQuit(Runnable r) {
        this.onQuit = r;
    }

    public void stop() {
        timer.stop();
        sound.close();
    }

    private void installKeys() {
        addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) { onKey(e.getKeyCode(), true); }
            @Override public void keyReleased(KeyEvent e) { onKey(e.getKeyCode(), false); }
        });

        // 用 InputMap/ActionMap 捕获方向键，避免被 Swing 焦点遍历吃掉。
        // 注意：方向键被 InputMap 消费后 onKey 收不到，lastMoveDir 必须在这里同步更新。
        bind("pressed LEFT", () -> { keyLeft = true; lastMoveDir = -1; });
        bind("released LEFT", () -> keyLeft = false);
        bind("pressed RIGHT", () -> { keyRight = true; lastMoveDir = 1; });
        bind("released RIGHT", () -> keyRight = false);
        bind("pressed SPACE", () -> keyFire = true);
        bind("released SPACE", () -> keyFire = false);
    }

    private void bind(String stroke, Runnable r) {
        getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(stroke), stroke);
        getActionMap().put(stroke, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { r.run(); }
        });
    }

    private void onKey(int code, boolean down) {
        switch (code) {
            case KeyEvent.VK_LEFT:  keyLeft = down; if (down) lastMoveDir = -1; break;
            case KeyEvent.VK_A:     keyLeftA = down; if (down) lastMoveDir = -1; break;
            case KeyEvent.VK_RIGHT: keyRight = down; if (down) lastMoveDir = 1; break;
            case KeyEvent.VK_D:     keyRightD = down; if (down) lastMoveDir = 1; break;
            case KeyEvent.VK_SPACE: keyFire = down; break;
            case KeyEvent.VK_J:     keyFireJ = down; break;
            case KeyEvent.VK_K:     keyFireK = down; break;
            case KeyEvent.VK_ENTER:
                // Enter 开单人局；2 键开双人轮流局（重开时同样可选，不必先回标题）
                if (down && (world.state() == GameState.TITLE
                        || world.state() == GameState.GAME_OVER)) {
                    world.startGame();
                }
                break;
            case KeyEvent.VK_2:
                if (down && (world.state() == GameState.TITLE
                        || world.state() == GameState.GAME_OVER)) {
                    world.startGame(true);
                }
                break;
            case KeyEvent.VK_P:
            case KeyEvent.VK_ESCAPE:
                if (down) onPauseOrQuit();
                break;
            case KeyEvent.VK_M:
                if (down) sound.toggleMute();
                break;
            case KeyEvent.VK_F1:
                // 调试叠层（需求 §5 可观测性）。只是显示开关，不改变任何游戏状态。
                if (down) renderer.setDebug(!renderer.isDebug());
                break;
            default: break;
        }
    }

    /** P/Esc：标题态退出，其余态切换暂停（需求 §3.9）。 */
    private void onPauseOrQuit() {
        if (world.state() == GameState.TITLE) {
            if (onQuit != null) onQuit.run();
        } else {
            world.togglePause();
        }
    }

    /** 主循环：按真实流逝时间推进固定步长的逻辑。 */
    private void tick() {
        long now = System.nanoTime();
        double elapsed = (now - lastNano) / 1_000_000_000.0;
        lastNano = now;

        // 防止长时间挂起（如系统休眠）后一次性补算巨量步数
        if (elapsed > 0.25) elapsed = 0.25;
        accumulator += elapsed;

        int steps = 0;
        // 双人轮流时两套键位分属两人：1P = 方向键/空格(+K)，2P = A/D/J。
        // 单人时两套都响应（原来的行为），双人时只认当前玩家那套——
        // 否则轮流上场时另一人按着键会「隔空操控」不属于自己的炮台。
        boolean anyLeft, anyRight, fire;
        if (world.twoPlayer() && world.activePlayer() == 1) {
            anyLeft = keyLeftA;
            anyRight = keyRightD;
            fire = keyFireJ;
        } else {
            anyLeft = keyLeft || keyLeftA;
            anyRight = keyRight || keyRightD;
            fire = keyFire || keyFireJ || keyFireK;
        }
        // 左右同时按住时以最后按下的方向为准（需求 §3.9）
        boolean left, right;
        if (anyLeft && anyRight) {
            left = lastMoveDir <= 0;
            right = lastMoveDir > 0;
        } else {
            left = anyLeft;
            right = anyRight;
        }
        while (accumulator >= STEP && steps < MAX_CATCHUP) {
            Input in = Input.of(left, right, fire);
            world.step(STEP, in);
            accumulator -= STEP;
            steps++;
        }
        if (steps == MAX_CATCHUP) accumulator = 0;

        drainSounds();
        persistHiScore();
        updateFps(elapsed);
        repaint();
    }

    /**
     * 平滑 FPS 统计，供 F1 叠层显示（需求 §5「F1 显示 FPS」）。
     *
     * <p>用指数滑动平均而不是「每秒计帧数」：后者在卡顿时会显示 0 或跳变，
     * 看起来像掉帧比实际更严重。0.1 的系数约 10 帧收敛，反应足够快又不抖。
     */
    private void updateFps(double elapsed) {
        if (elapsed <= 1e-9) return;
        double inst = 1.0 / elapsed;
        fps = fps <= 0 ? inst : fps * 0.9 + inst * 0.1;
    }

    /** 结束时把最高分写盘；只在分数增长时落一次，避免每帧 IO。 */
    private void persistHiScore() {
        if (world.state() != GameState.GAME_OVER) return;
        if (world.hiScore() <= savedHiScore) return;
        savedHiScore = world.hiScore();
        HighScoreStore.save(savedHiScore);
    }

    private void drainSounds() {
        for (GameEvent ev : world.drainEvents()) {
            switch (ev) {
                case PLAYER_FIRE: sound.fire(); break;
                case GAME_START: sound.gameStartMelody(); break;
                case ENEMY_DIVE: sound.enemyDive(); break;
                case FLAGSHIP_DIVE: sound.flagshipDive(); break;
                case ENEMY_HIT: sound.enemyDie(); break;
                case FLAGSHIP_HIT: sound.flagshipDie(); break;
                case PLAYER_DIE: sound.playerDie(); break;
                case BONUS_LIFE: sound.bonusLife(); break;
                case BASS_PULSE: sound.bassPulse(); break;
                default: break;
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0.create();
        try {
            renderer.setFps(fps);
            renderer.begin(g);
            renderer.draw(g, world);
        } finally {
            g.dispose();
        }
    }
}
