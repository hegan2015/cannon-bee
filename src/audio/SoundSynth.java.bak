package audio;

import java.util.HashMap;
import java.util.Map;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

/**
 * 采样库播放器：音效在首次使用时<b>渲染一次</b>成 16-bit PCM 样本并缓存，
 * 之后每次触发都是纯粹的样本回放。
 *
 * <p><b>为什么改成"采样库"而不是每次现算</b>：
 * <ul>
 *   <li>旧实现每次触发都跑一遍波形循环，8-bit、22050Hz、振幅只有 100/127。
 *       8-bit 的动态范围约 42dB，底噪明显，长音（如 1400ms 俯冲）尤其发闷。</li>
 *   <li>改成 16-bit / 44100Hz 后动态范围约 96dB，同一套波形听起来干净得多。</li>
 *   <li>样本只算一次：同一个音效重复触发（背景低音每秒 1~2 次）不再重复做浮点运算，
 *       也不会因为每次计算的浮点误差出现细微差异。</li>
 * </ul>
 *
 * <p><b>这里没有街机原版采样</b>：项目约束是「无外部资源、音效运行时合成」
 * （见 docs/01-requirements.md §5）。所谓"采样"指的是<b>样本化回放</b>这一
 * 播放架构，波形仍由代码合成，不包含任何 Namco 版权音频。
 * 原版采样需要 ROM 与授权，不在本项目范围内。
 *
 * <p><b>失败必须静默降级</b>：无头服务器、CI、没声卡的机器上都拿不到
 * {@link SourceDataLine}。此时 {@link #available} 为 false，所有播放方法直接返回，
 * 绝不能抛异常——否则自测和后台启动都会崩。
 */
public final class SoundSynth implements AutoCloseable {

    /** 16-bit 需要 44.1kHz 才不至于浪费位深；样本量对内存无压力。 */
    private static final float SAMPLE_RATE = 44100f;

    /** 16-bit 有符号满量程。 */
    private static final double FULL_SCALE = 32767.0;

    private final SourceDataLine line;
    private final boolean ok;

    /** 已渲染样本：key = 参数签名，value = 16-bit 小端 PCM。单线程访问。 */
    private final Map<String, byte[]> bank = new HashMap<>();

    public SoundSynth() {
        SourceDataLine l = null;
        boolean good = false;
        try {
            // 16-bit 有符号、单声道、小端
            AudioFormat fmt = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
            l = AudioSystem.getSourceDataLine(fmt);
            l.open(fmt, (int) SAMPLE_RATE / 4);
            l.start();
            good = true;
        } catch (Throwable t) {
            // 无音频设备：静默降级，游戏照常运行
            if (l != null) {
                try { l.close(); } catch (Throwable ignored) { /* 忽略 */ }
            }
            l = null;
            good = false;
        }
        this.line = l;
        this.ok = good;
    }

    public boolean available() {
        return ok;
    }

    /**
     * 播放一段方波（滑音）。
     *
     * @param hz    频率（赫兹）
     * @param ms    时长（毫秒）
     * @param vol   音量 0..1
     * @param sweep 结束时相对起始频率的倍率（1.0 = 不滑音）；下滑音用来做"下坠"感
     */
    public void tone(double hz, int ms, double vol, double sweep) {
        if (!ok) return;
        String key = "tone:" + hz + ":" + ms + ":" + vol + ":" + sweep;
        play(cached(key, () -> renderTone(hz, ms, vol, sweep)));
    }

    /**
     * 播放带颤音（vibrato）的方波。
     *
     * <p><b>为什么需要这个</b>：原版街机俯冲音的标志性特征是「快速颤动 + 音高下行」
     * 的 warble 感，而 {@link #tone} 只能做单调线性滑音，怎么调都不像。
     * 颤音必须由「频率被正弦调制」产生，这是另一个合成路径。
     *
     * @param hzFrom   起始频率
     * @param hzTo     结束频率（下行 = hzTo &lt; hzFrom，制造俯冲下坠感）
     * @param ms       时长（毫秒）
     * @param vol      音量 0..1
     * @param vibRate  颤动速率（Hz）
     * @param vibDepth 颤动深度（相对频率的比例，0.2 = ±20%）
     */
    public void toneVibrato(double hzFrom, double hzTo, int ms, double vol,
                            double vibRate, double vibDepth) {
        if (!ok) return;
        String key = "vib:" + hzFrom + ":" + hzTo + ":" + ms + ":" + vol
                + ":" + vibRate + ":" + vibDepth;
        play(cached(key, () -> renderVibrato(hzFrom, hzTo, ms, vol, vibRate, vibDepth)));
    }

    /**
     * 多音齐奏：若干个音高<b>同时</b>发声，产生拍频（beat）或和弦质感。
     *
     * <p><b>为什么需要这个</b>：单音只能发一种「方波哨音」。旗舰需要一听就
     * <b>不是同一种乐器</b>的声音，只能靠同时发声的多个频率制造新音色：
     * <ul>
     *   <li>两个相近频率（如 300 + 318）→ 拍频，听感是"嗡鸣/颤动"</li>
     *   <li>成倍数频率（如 200 + 400）→ 和弦，听感厚实、有"金属感"</li>
     * </ul>
     *
     * @param freqs 同时发声的频率数组（长度 ≥1）
     * @param ms    时长（毫秒）
     * @param vol   总音量 0..1（内部按音数均分，不会因音多而爆音）
     * @param sweep 结束时相对起始频率的倍率（1.0 = 不滑音，&lt;1 = 整体下坠）
     * @param vibRate 颤音频率（Hz），0 = 不颤
     * @param vibDepth 颤音深度（相对幅度），0 = 不颤
     */
    public void toneMix(double[] freqs, int ms, double vol, double sweep,
                        double vibRate, double vibDepth) {
        if (!ok || freqs.length == 0) return;
        StringBuilder kb = new StringBuilder("mix:");
        for (double f : freqs) kb.append(f).append(',');
        kb.append(ms).append(':').append(vol).append(':').append(sweep)
          .append(':').append(vibRate).append(':').append(vibDepth);
        String key = kb.toString();
        play(cached(key, () -> renderMix(freqs, ms, vol, sweep, vibRate, vibDepth)));
    }

    /** 播放白噪爆发，用于爆炸（纯方波做不出碎裂感）。 */
    public void noise(int ms, double vol) {
        if (!ok) return;
        String key = "noise:" + ms + ":" + vol;
        play(cached(key, () -> renderNoise(ms, vol)));
    }

    // ---------------------------------------------------------------- 采样库

    // --- 以下为包内测试入口：不打开音频设备，只验证渲染结果（无头 CI 可跑） ---

    static byte[] sampleTone(double hz, int ms, double vol, double sweep) {
        return renderTone(hz, ms, vol, sweep);
    }

    static byte[] sampleMix(double[] freqs, int ms, double vol, double sweep,
                            double vibRate, double vibDepth) {
        return renderMix(freqs, ms, vol, sweep, vibRate, vibDepth);
    }

    static byte[] sampleNoise(int ms, double vol) {
        return renderNoise(ms, vol);
    }

    /** 期望的 16-bit 单声道字节数（样本数 × 2）。 */
    static int expectedBytes(int ms) {
        return sampleCount(ms) * 2;
    }

    private interface Renderer {
        byte[] render();
    }

    /**
     * 取缓存样本；没有就渲染一次存进去。
     *
     * <p>放在播放线程里惰性生成：同一个音效第一次播放时有少量渲染开销（约几毫秒），
     * 之后全部命中缓存。启动阶段不预渲染是为了不让没声卡的机器白算。
     */
    private byte[] cached(String key, Renderer r) {
        byte[] s = bank.get(key);
        if (s == null) {
            try {
                s = r.render();
            } catch (Throwable t) {
                s = new byte[0];
            }
            bank.put(key, s);
        }
        return s;
    }

    private void play(byte[] sample) {
        if (sample.length == 0) return;
        try {
            line.write(sample, 0, sample.length);
        } catch (Throwable ignored) {
            // 播放失败不影响游戏
        }
    }

    // ---------------------------------------------------------------- 波形渲染

    /** 一轮振荡：方波，返回 -1 或 +1。 */
    private static double square(double phase) {
        return Math.sin(phase) >= 0 ? 1 : -1;
    }

    private static byte[] renderTone(double hz, int ms, double vol, double sweep) {
        int n = sampleCount(ms);
        byte[] buf = new byte[n * 2];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;
            double f = hz * (1 + (sweep - 1) * t);
            phase += 2 * Math.PI * f / SAMPLE_RATE;
            double env = vol * (1 - t * 0.85);
            writeSample(buf, i, square(phase) * env);
        }
        return buf;
    }

    private static byte[] renderVibrato(double hzFrom, double hzTo, int ms, double vol,
                                        double vibRate, double vibDepth) {
        int n = sampleCount(ms);
        byte[] buf = new byte[n * 2];
        double phase = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;
            double base = hzFrom + (hzTo - hzFrom) * t;
            double vib = 1 + vibDepth * Math.sin(2 * Math.PI * vibRate * i / SAMPLE_RATE);
            phase += 2 * Math.PI * (base * vib) / SAMPLE_RATE;
            writeSample(buf, i, square(phase) * vol * envelope(t, ms));
        }
        return buf;
    }

    private static byte[] renderMix(double[] freqs, int ms, double vol, double sweep,
                                    double vibRate, double vibDepth) {
        int n = sampleCount(ms);
        byte[] buf = new byte[n * 2];
        double[] phases = new double[freqs.length];
        // 按音数均分振幅：叠加后峰值仍不超过 vol，避免破音
        double amp = vol / freqs.length;
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;
            double sec = (double) i / SAMPLE_RATE;
            double vib = 1 + vibDepth * Math.sin(2 * Math.PI * vibRate * sec);
            double sum = 0;
            for (int k = 0; k < freqs.length; k++) {
                double f = freqs[k] * vib * (1 + (sweep - 1) * t);
                phases[k] += 2 * Math.PI * f / SAMPLE_RATE;
                sum += square(phases[k]);
            }
            writeSample(buf, i, sum * amp * envelope(t, ms));
        }
        return buf;
    }

    private static byte[] renderNoise(int ms, double vol) {
        int n = sampleCount(ms);
        byte[] buf = new byte[n * 2];
        // 固定种子：同一个音效每次渲染结果完全一致（可复现）
        java.util.Random r = new java.util.Random(12345);
        for (int i = 0; i < n; i++) {
            double t = (double) i / n;
            double v = (r.nextDouble() * 2 - 1) * vol * (1 - t);
            writeSample(buf, i, v);
        }
        return buf;
    }

    private static int sampleCount(int ms) {
        return Math.max(1, (int) (SAMPLE_RATE * ms / 1000.0));
    }

    /**
     * 写一个 16-bit 小端样本，带软削波。
     *
     * <p>软削波（tanh 型）而不是硬夹紧：多层叠加（噪声 + 低频 + 哀鸣）时，
     * 硬夹紧会把超出部分的波形直接抹平，听感是"劈"；软削波把峰值压圆，
     * 爆音时仍是可控的"闷响"。
     */
    private static void writeSample(byte[] buf, int index, double v) {
        double s = Math.tanh(v * 1.1) * FULL_SCALE;
        short pcm = (short) Math.max(-32768, Math.min(32767, Math.round(s)));
        buf[index * 2] = (byte) (pcm & 0xFF);
        buf[index * 2 + 1] = (byte) ((pcm >> 8) & 0xFF);
    }

    /**
     * 平滑包络：短起音 + 尾部释放。
     *
     * <p>直接用方波截断会在首尾产生「咔哒」爆音（波形突变的直流跳变），
     * 所以两端都要渐变到 0。
     *
     * <p><b>为什么用绝对毫秒而不是时长比例</b>：比例式释放会让长音的尾巴过长，
     * 听起来是「拖着散掉」，而短音又释放过快。固定 8ms 起音、90ms 释放，
     * 无论音多长，起收都干脆。
     */
    private static double envelope(double t, int ms) {
        double total = Math.max(ms, 1);
        double attackMs = Math.min(8, total * 0.3);
        double releaseMs = Math.min(90, total * 0.35);
        double a = attackMs / total;
        double r = 1 - releaseMs / total;
        if (t < a) return t / a;
        if (t > r) return (1 - t) / (1 - r);
        return 1.0;
    }

    @Override
    public void close() {
        if (line != null) {
            try { line.stop(); line.close(); } catch (Throwable ignored) { /* 忽略 */ }
        }
        bank.clear();
    }
}
