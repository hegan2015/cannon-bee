package audio;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

/**
 * 音效试听台：把候选波形做成按钮，点一下听一个。
 *
 * <p><b>为什么需要这个东西</b>：调音效时「听起来不对」是主观判断，
 * 而写代码的人（或 agent）听不到音频输出，只能靠文字描述反推波形，
 * 结果就是来回试参数、每次都不准。把候选并排摆出来、由听得见的人
 * 直接指「第几个」，一轮就能收敛。
 *
 * <p>运行：{@code ./run.sh --sound}
 */
public final class SoundLab {

    private final SoundSynth synth = new SoundSynth();
    /** 单线程：write 是阻塞调用，必须在非 EDT 线程排队播放。 */
    private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "soundlab");
        t.setDaemon(true);
        return t;
    });

    /** 一个候选音效：标签 + 合成动作。 */
    private record Variant(String id, String desc, Runnable play) {}

    private final List<Variant> variants = new ArrayList<>();

    /** 显示"正在播放哪个"，避免连播时听混了不知道放到哪。 */
    private final JLabel nowPlaying = new JLabel();

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new SoundLab().show());
    }

    private SoundLab() {
        buildVariants();
    }

    private void buildVariants() {
        // ================= 普通蜂俯冲 =================
        add("D1", "当前版 520→300 170ms 颤32Hz±22%",
                () -> synth.toneVibrato(520, 300, 170, 0.11, 32, 0.22));

        add("D2", "更短更脆 700→520 110ms 颤40Hz±15%",
                () -> synth.toneVibrato(700, 520, 110, 0.13, 40, 0.15));

        add("D3", "低沉 320→200 200ms 颤24Hz±28%",
                () -> synth.toneVibrato(320, 200, 200, 0.13, 24, 0.28));

        add("D4", "快速颤动(近乎颤音失真) 620→420 150ms 颤55Hz±12%",
                () -> synth.toneVibrato(620, 420, 150, 0.12, 55, 0.12));

        add("D5", "单片下滑 无颤音 800→220 180ms",
                () -> synth.tone(800, 180, 0.12, 220.0 / 800.0));

        add("D6", "两连短音 900 / 700 各 60ms",
                () -> {
                    synth.tone(900, 60, 0.12, 1.0);
                    synth.tone(700, 60, 0.12, 1.0);
                });

        add("D7", "长颤音 420→160 260ms 颤18Hz±35%",
                () -> synth.toneVibrato(420, 160, 260, 0.12, 18, 0.35));

        add("D8", "高频尖叫 900→600 90ms 颤45Hz±20%",
                () -> synth.toneVibrato(900, 600, 90, 0.12, 45, 0.20));

        add("D9", "极短嘀 700Hz 55ms 定频",
                () -> synth.tone(700, 55, 0.13, 1.0));

        // ===== 长版本（用户反馈：声音要长）=====
        add("D10", "长颤音 400→160 400ms 颤16Hz±35%",
                () -> synth.toneVibrato(400, 160, 400, 0.12, 16, 0.35));

        add("D11", "长颤音 460→150 550ms 颤14Hz±38%",
                () -> synth.toneVibrato(460, 150, 550, 0.12, 14, 0.38));

        add("D12", "很长 520→120 700ms 颤12Hz±40%",
                () -> synth.toneVibrato(520, 120, 700, 0.12, 12, 0.40));

        add("D13", "长且高频起 760→200 500ms 颤20Hz±30%",
                () -> synth.toneVibrato(760, 200, 500, 0.12, 20, 0.30));

        add("D14", "超长下坠 600→90 900ms 颤10Hz±42%",
                () -> synth.toneVibrato(600, 90, 900, 0.12, 10, 0.42));

        add("D15", "长颤+尾噪 420→150 600ms 加 120ms 噪声",
                () -> {
                    synth.toneVibrato(420, 150, 600, 0.12, 15, 0.36);
                    synth.noise(120, 0.10);
                });

        // ================= 旗舰俯冲 =================
        add("F1", "当前版 380→180 240ms 颤26Hz±30%",
                () -> synth.toneVibrato(380, 180, 240, 0.17, 26, 0.30));

        add("F2", "更低更重 260→120 300ms 颤20Hz±35%",
                () -> synth.toneVibrato(260, 120, 300, 0.20, 20, 0.35));

        add("F3", "沉重双音 200Hz + 140Hz 各 120ms",
                () -> {
                    synth.tone(200, 120, 0.20, 0.8);
                    synth.tone(140, 120, 0.20, 0.8);
                });

        add("F4", "低频长颤 300→100 350ms 颤14Hz±40%",
                () -> synth.toneVibrato(300, 100, 350, 0.18, 14, 0.40));

        // ---- F5 起：换音色（多音齐奏），刻意区别于普通蜂的单音啸叫 ----
        add("F5", "拍频下坠 300+318→200+212 900ms（嗡鸣）",
                () -> synth.toneMix(new double[]{300, 318}, 900, 0.20, 0.667, 0, 0));

        add("F6", "八度和弦下坠 200+400→100+200 800ms（厚实）",
                () -> synth.toneMix(new double[]{200, 400}, 800, 0.22, 0.5, 0, 0));

        add("F7", "三连警报升调 220→330→440 各130ms（滴滴滴）",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                });

        add("F8", "低频双音长鸣 160+168 800ms（沉重嗡嗡）",
                () -> synth.toneMix(new double[]{160, 168}, 800, 0.22, 1.0, 0, 0));

        add("F9", "五度和弦下坠 150+225→90+135 900ms",
                () -> synth.toneMix(new double[]{150, 225}, 900, 0.22, 0.6, 0, 0));

        add("F10", "吼叫 低频 120Hz 长音 + 噪声 600ms",
                () -> {
                    synth.tone(120, 600, 0.22, 0.7);
                    synth.noise(600, 0.12);
                });

        add("F11", "三重和弦下坠 180+270+360→90+135+180 900ms",
                () -> synth.toneMix(new double[]{180, 270, 360}, 900, 0.24, 0.5, 0, 0));

        // ================= 击落旗舰 =================
        add("K1", "当前版 190Hz 200ms + 噪声 260ms",
                () -> {
                    synth.tone(190, 200, 0.32, 0.45);
                    synth.noise(260, 0.38);
                });

        add("K2", "更炸 120Hz 260ms + 噪声 320ms",
                () -> {
                    synth.tone(120, 260, 0.36, 0.35);
                    synth.noise(320, 0.45);
                });

        // ========== G：普通蜂改和弦（用户要求“小蜂的声音改成和弦”）==========
        add("G1", "五度 380+570→91+137 900ms 颤10Hz（当前版）",
                () -> synth.toneMix(new double[]{380, 570}, 900, 0.14, 0.24, 10, 0.42));

        add("G2", "大三度 380+475→91+114 900ms 颤10Hz（饱满协和）",
                () -> synth.toneMix(new double[]{380, 475}, 900, 0.14, 0.24, 10, 0.42));

        add("G3", "纯四度 380+507→91+122 900ms 颤10Hz",
                () -> synth.toneMix(new double[]{380, 507}, 900, 0.14, 0.24, 10, 0.42));

        add("G4", "五度+八度 380+570+760→91+137+182 900ms（更厚）",
                () -> synth.toneMix(new double[]{380, 570, 760}, 900, 0.16, 0.24, 10, 0.42));

        add("G5", "拍频 380+395→91+95 900ms（嗡鸣抖动感）",
                () -> synth.toneMix(new double[]{380, 395}, 900, 0.15, 0.24, 0, 0));

        add("G6", "五度 高一点 480+720→115+173 900ms 颤10Hz",
                () -> synth.toneMix(new double[]{480, 720}, 900, 0.14, 0.24, 10, 0.42));

        add("G7", "五度 低一点 300+450→72+108 900ms 颤10Hz",
                () -> synth.toneMix(new double[]{300, 450}, 900, 0.14, 0.24, 10, 0.42));

        add("G8", "五度 不颤 380+570→91+137 900ms（纯和弦）",
                () -> synth.toneMix(new double[]{380, 570}, 900, 0.15, 0.24, 0, 0));

        // ========== H：蜂王加长（用户要求“再加长一点”）==========
        add("H1", "八度 200+400 1000ms 颤8Hz（当前为1200ms）",
                () -> synth.toneMix(new double[]{200, 400}, 1000, 0.22, 0.5, 8, 0.3));

        add("H2", "八度 200+400→100+200 1200ms 颤8Hz（当前版）",
                () -> synth.toneMix(new double[]{200, 400}, 1200, 0.22, 0.5, 8, 0.3));

        add("H3", "八度 200+400→100+200 1600ms 颤8Hz（更长）",
                () -> synth.toneMix(new double[]{200, 400}, 1600, 0.22, 0.5, 8, 0.3));

        add("H4", "八度 200+400→100+200 2000ms 颤6Hz（很长）",
                () -> synth.toneMix(new double[]{200, 400}, 2000, 0.22, 0.5, 6, 0.3));

        add("H5", "八度+五度 200+400+600 1500ms 颤8Hz（最厚）",
                () -> synth.toneMix(new double[]{200, 400, 600}, 1500, 0.24, 0.5, 8, 0.3));

        add("H6", "八度 150+300→75+150 1500ms 颤7Hz（更低更沉）",
                () -> synth.toneMix(new double[]{150, 300}, 1500, 0.24, 0.5, 7, 0.3));

        add("H7", "八度不颤 200+400→100+200 1500ms（纯净长鸣）",
                () -> synth.toneMix(new double[]{200, 400}, 1500, 0.22, 0.5, 0, 0));

        // ========== J：蜂王 = F7 警报 + F5 拍频（用户指定组合）==========
        add("J1", "F7 + F5(1200ms) 组合",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                    synth.toneMix(new double[]{300, 318}, 1200, 0.20, 0.667, 0, 0);
                });

        add("J2", "F7 + F5(1400ms) 组合（当前版）",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                    synth.toneMix(new double[]{300, 318}, 1400, 0.20, 0.667, 0, 0);
                });

        add("J3", "F7 + F5(1800ms) 组合（更长）",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                    synth.toneMix(new double[]{300, 318}, 1800, 0.20, 0.667, 0, 0);
                });

        add("J4", "F7 + F5(2200ms) 组合（很长）",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                    synth.toneMix(new double[]{300, 318}, 2200, 0.20, 0.667, 0, 0);
                });

        add("J5", "F5(1400ms) + F7（顺序反过来）",
                () -> {
                    synth.toneMix(new double[]{300, 318}, 1400, 0.20, 0.667, 0, 0);
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                });

        add("J6", "F7 + F5(1400ms) + F7收尾（警报收束）",
                () -> {
                    synth.tone(220, 130, 0.22, 1.0);
                    synth.tone(330, 130, 0.22, 1.0);
                    synth.tone(440, 200, 0.22, 1.0);
                    synth.toneMix(new double[]{300, 318}, 1400, 0.20, 0.667, 0, 0);
                    synth.tone(440, 150, 0.20, 1.0);
                });

        // ========== K：小蜂 = F6 八度和弦，各长度 ==========
        add("K1", "F6 八度 200+400→100+200 800ms（原始 F6）",
                () -> synth.toneMix(new double[]{200, 400}, 800, 0.14, 0.5, 0, 0));

        add("K2", "F6 八度 1000ms",
                () -> synth.toneMix(new double[]{200, 400}, 1000, 0.14, 0.5, 0, 0));

        add("K3", "F6 八度 1300ms（当前游戏）",
                () -> synth.toneMix(new double[]{200, 400}, 1300, 0.14, 0.5, 0, 0));

        add("K4", "F6 八度 1600ms",
                () -> synth.toneMix(new double[]{200, 400}, 1600, 0.14, 0.5, 0, 0));

        add("K5", "F6 八度 2000ms（更长）",
                () -> synth.toneMix(new double[]{200, 400}, 2000, 0.14, 0.5, 0, 0));

        add("K6", "F6 八度 1300ms 音量加重 0.20",
                () -> synth.toneMix(new double[]{200, 400}, 1300, 0.20, 0.5, 0, 0));
    }

    private void add(String id, String desc, Runnable play) {
        variants.add(new Variant(id, desc, play));
    }

    private void show() {
        JFrame f = new JFrame("音效试听台 · 点一下听一个");
        f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);

        JLabel head = new JLabel("点按钮试听；告诉 agent「第几个接近、要快还是慢、要高还是低」");
        head.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        JPanel grid = new JPanel(new GridLayout(0, 1, 0, 4));
        grid.setBorder(BorderFactory.createEmptyBorder(6, 10, 6, 10));

        for (Variant v : variants) {
            JButton b = new JButton(v.id() + "   " + v.desc());
            b.setHorizontalAlignment(JButton.LEFT);
            b.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            b.addActionListener(e -> play(v));
            grid.add(b);
        }

        JButton replayAll = new JButton("▶ 依次播放 D1…D9");
        replayAll.addActionListener(e -> {
            for (Variant v : variants) {
                if (v.id().startsWith("D")) play(v);
            }
        });

        // 音色要靠“并排对比”才能分辨，所以给新两组各配一个连续播放按钮
        JButton playG = new JButton("▶ 依次播放 G（普通蜂和弦）");
        playG.addActionListener(e -> replayPrefix("G"));
        JButton playH = new JButton("▶ 依次播放 H（蜂王加长）");
        playH.addActionListener(e -> replayPrefix("H"));
        JButton playJ = new JButton("▶ 依次播放 J（F7+F5 组合）");
        playJ.addActionListener(e -> replayPrefix("J"));
        JButton playK = new JButton("▶ 依次播放 K（小蜂 F6 各长度）");
        playK.addActionListener(e -> replayPrefix("K"));
        JButton compare = new JButton("▶ 对比 K3（小蜂）和 J2（蜂王）");
        compare.addActionListener(e -> {
            Variant g = find("K3"), h = find("J2");
            if (g != null) play(g);
            if (h != null) play(h);
        });

        JPanel south = new JPanel(new GridLayout(6, 1, 0, 3));
        south.add(replayAll);
        south.add(playG);
        south.add(playH);
        south.add(playJ);
        south.add(playK);
        south.add(compare);

        nowPlaying.setBorder(BorderFactory.createEmptyBorder(6, 10, 2, 10));
        nowPlaying.setFont(new Font(Font.MONOSPACED, Font.BOLD, 13));
        nowPlaying.setText("点任意按钮试听");

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(nowPlaying, BorderLayout.NORTH);
        bottom.add(south, BorderLayout.CENTER);

        if (!synth.available()) {
            head.setText("⚠ 没有可用音频设备，按钮点了也没声音");
        }

        f.add(head, BorderLayout.NORTH);
        f.add(new JScrollPane(grid), BorderLayout.CENTER);
        f.add(bottom, BorderLayout.SOUTH);
        f.pack();
        f.setLocationRelativeTo(null);
        f.setVisible(true);
    }

    /** 按前缀连续播放（带间隔，否则排队太密听不清）。 */
    private void replayPrefix(String prefix) {
        for (Variant v : variants) {
            if (v.id().startsWith(prefix)) {
                play(v);
                try {
                    Thread.sleep(60);   // 轻微间隔，让上一个音先起头
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private Variant find(String id) {
        for (Variant v : variants) {
            if (v.id().equals(id)) return v;
        }
        return null;
    }

    private void play(Variant v) {
        nowPlaying.setText("▶ " + v.id() + "  " + v.desc());
        try {
            pool.submit(v.play());
        } catch (Throwable ignored) {
            // 音效不是关键路径
        }
    }
}
