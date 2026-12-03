package audio;

/**
 * 面向游戏的音效入口：把 {@link SoundSynth} 包成"发射后不管"的异步调用。
 *
 * <p><b>为什么必须异步</b>：{@code SourceDataLine.write} 是阻塞调用，
 * 一段 200ms 的音效会让主循环卡 200ms，直接掉帧、手感崩坏。
 * 这里用单线程执行器排队播放，游戏逻辑永不被音频设备拖慢。
 *
 * <p>没有音频设备时 {@link SoundSynth#available()} 为 false，
 * 所有方法空转，不会有任何线程或资源开销。
 */
public final class SoundPlayer implements AutoCloseable {

    private final SoundSynth synth;
    private final java.util.concurrent.ExecutorService pool;
    /** 静音开关：为 true 时所有音效空转，但音频线程照常存在（切换即时生效）。 */
    private volatile boolean muted;

    public SoundPlayer() {
        this.synth = new SoundSynth();
        this.pool = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sound");
            t.setDaemon(true);   // 守护线程：绝不阻止 JVM 退出
            return t;
        });
    }

    /** 玩家开火：短促上扬。 */
    public void fire() {
        submit(() -> synth.tone(880, 45, 0.20, 1.6));
    }

    /**
     * 一局开始：开场旋律（原版 COMPLEX_SOUNDS 序列 $1E68）。
     *
     * <p><b>为什么是"一段旋律"而不是"一个音"</b>：原版的开场是全作唯一一段
     * 有音高走向的曲子——上行琶音后落回主音，约 1.2 秒。缺了它，开局只是
     * 安静地开始，少了"仪式感"这一层。
     *
     * <p><b>音高数据来源</b>：原版由声音 CPU 逐字节吐出频率表（$1E68 起的序列），
     * 该 ROM 数据本环境未取得 dump。这里的音高是按听感重写的 A 小调琶音
     * （A3-E4-A4-C5-E5 → 落回 A4），<b>不宣称与原版逐音一致</b>。
     *
     * <p><b>为什么只有约 500ms</b>：本项目的 {@code SoundPlayer} 是<b>单线程排队</b>、
     * 不做混音——{@code submit} 出去的任务在同一个线程里依次 {@code line.write}
     * 整段 PCM。旋律每长 1ms，玩家开局第一枪的音效就被顶后 1ms。
     * 原版硬件是混音的，旋律可以和射击声同时响；这里不行，所以旋律压到最短，
     * 只保留"上行琶音 → 落回主音"的骨架。
     */
    public void gameStartMelody() {
        submit(() -> {
            synth.tone(220, 60, 0.20, 1.0);    // A3
            synth.tone(330, 60, 0.20, 1.0);    // E4
            synth.tone(440, 60, 0.20, 1.0);    // A4
            synth.tone(523, 60, 0.20, 1.0);    // C5
            synth.tone(659, 80, 0.20, 1.0);    // E5
            synth.tone(440, 180, 0.22, 0.6);   // 落回 A4，收住
        });
    }

    /**
     * 普通蜜蜂脱队俯冲：<b>八度和弦</b>下坠（试听台 F6，加长到 1300ms）。
     *
     * <p><b>迭代过程</b>（试玩反馈驱动，每版都由用户试听后指定）：
     * <ol>
     *   <li>150ms 纯下滑音 —— "有渐变、比较长"，但没颤音</li>
     *   <li>55ms 定频 —— 太短，丢了原版标志性的颤音</li>
     *   <li>170ms 颤音 —— 有颤音，但"声音要长"</li>
     *   <li>900ms 单音长颤音（试听台 D14）—— 长度和颤音都对了</li>
     *   <li>五度和弦 380+570 —— 音色变厚</li>
     *   <li>本版：用户指定 <b>F6 八度和弦</b>（200+400 → 100+200）并加长</li>
     * </ol>
     *
     * <p><b>与蜂王如何区分</b>（这是本节最关键的设计约束）：
     * 蜂王 = F7 三连警报 + F5 <b>拍频</b>（300+318，两音相差 18Hz，产生嗡鸣抖动）。
     * 小蜂 = F6 <b>八度</b>（200+400，比例 2.0，和谐厚实）。
     * 两者音程关系不同（拍频 vs 八度），听感是"嗡鸣"与"和弦"两种质地；
     * 再叠加时长差异（小蜂 1300ms 单段 vs 蜂王 1860ms 两段），不会混淆。
     *
     * <p>下坠倍率 0.5：200→100Hz、400→200Hz，整体下沉一个八度，
     * 保留"从高处压下来"的坠落感。不加颤音（参数 0, 0）——八度本身
     * 已有足够厚度，再颤会糊成一团。
     */
    public void enemyDive() {
        submit(() -> synth.toneMix(new double[]{200, 400}, 1300, 0.14, 0.5, 0, 0));
    }

    /**
     * 旗舰（蜂王）脱队俯冲：<b>三连警报 + 加长拍频嗡鸣下坠</b>。
     *
     * <p><b>演化过程</b>：
     * <ol>
     *   <li>先与普通蜂共用 toneVibrato —— 只是频率低一点，听不出是蜂王</li>
     *   <li>改为八度和弦（F6）—— 音色区分开了，但用户觉得还不够醒目</li>
     *   <li>本版：由用户直接指定，取试听台 <b>F7 + F5</b> 两段组合</li>
     * </ol>
     *
     * <p><b>为什么是 F7 + F5 顺序两段</b>：
     * <ul>
     *   <li><b>F7 三连警报</b>（220→330→440 升调，共 460ms）：上行递进的
     *       "滴滴滴"，作用是<b>先声夺人</b>——蜂王还没下来就先把注意力拽过去。</li>
     *   <li><b>F5 拍频下坠</b>（300+318 → 200+212，加长至 1400ms）：两个相近
     *       频率差出 18Hz 拍频，产生嗡鸣般的抖动，配合整体下坠营造"重型物体
     *       压下来"的压迫感。</li>
     * </ul>
     * 合起来是"先警报、后压近"的两段式，流程上和普通蜂的单段啸叫完全不同，
     * 玩家能听出「大的要来了」。
     *
     * <p><b>时长</b>：460 + 1400 = 1860ms。按用户要求 F5 段由 900ms 加长至
     * 1400ms（普通蜂是 900ms 单段）。
     *
     * <p>参数来源：{@code SoundLab} 试听台 F7 / F5 候选，由用户指定组合。
     */
    public void flagshipDive() {
        submit(() -> {
            // 第一段：三连警报升调（F7），先声夺人
            synth.tone(220, 130, 0.22, 1.0);
            synth.tone(330, 130, 0.22, 1.0);
            synth.tone(440, 200, 0.22, 1.0);
            // 第二段：拍频下坠嗡鸣（F5），加长到 1400ms
            synth.toneMix(new double[]{300, 318}, 1400, 0.20, 0.667, 0, 0);
        });
    }

    /**
     * 击落旗舰：重低音爆 + 加长噪声，明显区别于普通蜂的单声爆。
     *
     * <p>此前 {@code GameEvent.FLAGSHIP_HIT} 一直被 UI 静默丢弃（无对应 case），
     * 打掉旗舰几乎听不出差别。旗舰是最高价值目标，必须给足反馈。
     */
    public void flagshipDie() {
        submit(() -> {
            synth.tone(190, 200, 0.32, 0.45);
            synth.noise(260, 0.38);
        });
    }

    /** 击落敌人：噪声爆。 */
    public void enemyDie() {
        submit(() -> synth.noise(90, 0.30));
    }

    /**
     * 玩家阵亡：全游戏最重的一声。
     *
     * <p><b>为什么频率不能低</b>（上一版的两个错）：
     * <ol>
     *   <li><b>能量掉进了次低频</b>。上一版是 {@code tone(220, sweep 0.35)} 与
     *       {@code tone(300, sweep 0.18)}，扫到收尾只剩 77Hz / 54Hz。
     *       笔记本与手机喇叭在 150Hz 以下几乎没有输出，实测主频走向是
     *       206→145→86Hz 和 292→163→68Hz，听感就是"几乎没有声音"。
     *       低频只能当厚度，不能当主体。</li>
     *   <li><b>"三层叠加"其实是三段拼接</b>。{@code SoundPlayer} 是单线程队列、
     *       逐段 {@code line.write} 整段 PCM，{@code submit} 里连续调三次
     *       只是排队执行——1220ms 内依次响"咚、哧、呜"，不是一次爆炸。</li>
     * </ol>
     *
     * <p>本版改法：闷响与哀鸣用 {@code toneMix} <b>真正同时</b>叠加（同一帧内
     * 多频率相加），基频 260/620Hz 收尾仍有 143/341Hz，落在可闻区；
     * 噪声段紧随其后当碎片。总长 620ms，短促有力。
     */
    public void playerDie() {
        submit(() -> {
            // 闷响 + 哀鸣同时压下来（真叠加，不是先后播放）
            synth.toneMix(new double[]{260, 620}, 300, 0.34, 0.55, 0, 0);
            // 碎片噪声：音量高于敌人爆炸（0.30），把"炸毁"钉实
            synth.noise(320, 0.42);
        });
    }

    /** 奖励命：明亮双音。 */
    public void bonusLife() {
        submit(() -> {
            synth.tone(1046, 80, 0.20, 1.0);
            synth.tone(1568, 120, 0.20, 1.0);
        });
    }

    /**
     * 背景低音"呼吸"：一记很短的 55Hz 闷响。
     *
     * <p><b>为什么是 55Hz</b>：接近人耳低频下限的低音，听感更接近"胸腔震动"
     * 而不是"听到一个音符"。它的作用不是好听的旋律，而是节奏锚点——
     * 让玩家在瞄准的间隙也感到时间在推进。
     *
     * <p><b>为什么要短（75ms）</b>：这个音每 0.5~1 秒响一次，全程循环。
     * 单次时长一长就会和前一次叠在播放线程里，节拍越跑越糊。
     * 75ms 远小于最短间隔 450ms，绝对不会叠。
     *
     * <p>音量 0.10 是全游戏最低：它是背景层，任何一声真实音效都必须压过它。
     */
    public void bassPulse() {
        submit(() -> synth.tone(55, 75, 0.10, 1.0));
    }

    private void submit(Runnable r) {
        if (muted) return;
        if (!synth.available()) return;
        try {
            pool.submit(r);
        } catch (Throwable ignored) {
            // 执行器已关闭等情况：忽略即可，音效不是关键路径
        }
    }

    /** 切换静音，返回切换后的状态（true = 已静音）。 */
    public boolean toggleMute() {
        muted = !muted;
        return muted;
    }

    public boolean isMuted() {
        return muted;
    }

    @Override
    public void close() {
        pool.shutdownNow();
        synth.close();
    }
}
