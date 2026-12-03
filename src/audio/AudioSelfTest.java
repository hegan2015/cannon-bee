package audio;

/**
 * 采样库自测：验证 16-bit 渲染正确性。不打开音频设备，无头可跑。
 *
 * <p><b>为什么单独一个入口</b>：{@code ./run.sh --test} 跑的是 model + ui 两个包，
 * audio 包的渲染逻辑此前没有任何断言覆盖。改成"预渲染采样库"后，
 * 位深、字节序、缓存都是容易出错又不容易被肉眼发现的地方。
 */
public final class AudioSelfTest {

    private AudioSelfTest() {}

    private static int pass = 0;
    private static int fail = 0;

    public static void main(String[] args) {
        // 1. 样本长度：16-bit ⇒ 字节数必须是样本数的两倍
        int ms = 1300;
        byte[] dive = SoundSynth.sampleMix(new double[]{200, 400}, ms, 0.14, 0.5, 0, 0);
        check("样本长度符合 44.1kHz/16-bit", dive.length == SoundSynth.expectedBytes(ms),
                "len=" + dive.length + " expect=" + SoundSynth.expectedBytes(ms));

        // 2. 确实是 16-bit：内容不能全是 0，也不能退化成 8-bit 的低位填充
        boolean nonZero = false;
        for (byte b : dive) {
            if (b != 0) { nonZero = true; break; }
        }
        check("样本非静音", nonZero, "all zero");

        // 3. 小端字节序 + 软削波：解析出的 short 必须在合法范围内且没有整数溢出痕迹
        int outOfRange = 0;
        int maxAbs = 0;
        for (int i = 0; i + 1 < dive.length; i += 2) {
            short s = (short) ((dive[i] & 0xFF) | (dive[i + 1] << 8));
            maxAbs = Math.max(maxAbs, Math.abs(s));
            if (s == Short.MIN_VALUE) outOfRange++;   // 溢出翻转的特征值
        }
        check("无整数溢出翻转", outOfRange == 0, "minValue=" + outOfRange);
        check("峰值不超过满量程", maxAbs <= 32767, "maxAbs=" + maxAbs);
        check("16-bit 动态范围被用上（峰值 > 8-bit 上限 127）", maxAbs > 127,
                "maxAbs=" + maxAbs);

        // 4. 噪声样本同样非空且长度正确
        byte[] noise = SoundSynth.sampleNoise(420, 0.34);
        check("噪声样本长度正确", noise.length == SoundSynth.expectedBytes(420),
                "len=" + noise.length);

        // 5. 可复现：同一参数两次渲染必须逐字节相同（固定种子）
        byte[] noise2 = SoundSynth.sampleNoise(420, 0.34);
        boolean same = noise.length == noise2.length;
        for (int i = 0; same && i < noise.length; i++) {
            if (noise[i] != noise2[i]) same = false;
        }
        check("同参数渲染可复现", same, "differs");

        // 6. 玩家死亡音效必须落在可闻区。
        //    上一版收尾只剩 77Hz/54Hz，喇叭放不出来，等于没有声音；
        //    这里卡住"收尾主频 > 150Hz"，防止以后又把频率调回次低频。
        byte[] dieTone = SoundSynth.sampleMix(new double[]{260, 620}, 300, 0.34, 0.55, 0, 0);
        double tailHz = tailFrequency(dieTone);
        check("玩家死亡音效收尾仍在可闻区（>150Hz）", tailHz > 150,
                "tail=" + Math.round(tailHz) + "Hz");

        System.out.println();
        System.out.println("AUDIO PASS " + pass + " / FAIL " + fail);
        if (fail > 0) System.exit(1);
    }

    /**
     * 用末段过零率估主频：方波每周期过零两次，f = 过零数 * 采样率 / (2 * 样本数)。
     *
     * <p>只看最后 25%：扫频音的音高在一段内是下滑的，收尾最低，
     * 而收尾正是最容易掉出可闻区的地方。
     */
    private static double tailFrequency(byte[] pcm) {
        int samples = pcm.length / 2;
        int from = samples * 3 / 4;
        int crossings = 0;
        int prev = 0;
        for (int i = from; i < samples; i++) {
            short s = (short) ((pcm[i * 2] & 0xFF) | (pcm[i * 2 + 1] << 8));
            int sign = s >= 0 ? 1 : -1;
            if (i > from && sign != prev) crossings++;
            prev = sign;
        }
        int counted = samples - from;
        if (counted <= 0) return 0;
        return crossings * 44100.0 / (2.0 * counted);
    }

    private static void check(String name, boolean cond, String detail) {
        if (cond) {
            pass++;
            System.out.println("  [PASS] " + name);
        } else {
            fail++;
            System.out.println("  [FAIL] " + name + "  ->  " + detail);
        }
    }
}
