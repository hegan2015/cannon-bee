package model;

/**
 * 确定性伪随机源。
 *
 * <p>为什么要自己写：自测需要「同一颗种子 + 同一串输入 = 同一结果」（需求 §7.2）。
 * {@code java.util.Random} 也能做到，但自造一个 4 行的 LCG 让「种子 → 序列」
 * 的关系一眼可见，调试时能直接手推。
 */
public final class Rand {

    private long seed;

    public Rand(long seed) {
        this.seed = seed == 0 ? 1 : seed;
    }

    /** [0,1) 均匀分布。 */
    public double next() {
        seed = (seed * 1103515245 + 12345) & 0x7fffffffL;
        return (double) seed / 0x7fffffffL;
    }

    /** [0,n) 整数。 */
    public int nextInt(int n) {
        if (n <= 0) return 0;
        return (int) (next() * n);
    }

    /** [lo,hi) 均匀分布。 */
    public double range(double lo, double hi) {
        return lo + next() * (hi - lo);
    }
}
