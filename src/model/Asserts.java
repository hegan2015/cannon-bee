package model;

/**
 * 极简断言工具。为什么不用 JUnit：
 *
 * <p>需求 §5 要求「`./run.sh --test` 无头跑全部用例，退出码即结论」，且「无外部资源」。
 * 引 JUnit 就要带 jar，破坏「零依赖、离线可玩」。这个类 30 行就够用，
 * 失败信息还能带上具体数值，比 JUnit 的 assertEquals 更直观。
 */
public final class Asserts {

    private Asserts() {}

    private static int passed;
    private static int failed;

    public static int passed() { return passed; }
    public static int failed() { return failed; }
    public static void resetCounters() { passed = 0; failed = 0; }

    public static void ok(String label) {
        passed++;
        System.out.println("  [PASS] " + label);
    }

    public static void fail(String label, String detail) {
        failed++;
        System.out.println("  [FAIL] " + label + "  ->  " + detail);
    }

    public static void that(String label, boolean cond, String detail) {
        if (cond) ok(label);
        else fail(label, detail);
    }

    public static void eq(String label, long actual, long expected) {
        that(label, actual == expected, "expected=" + expected + " actual=" + actual);
    }

    public static void eq(String label, double actual, double expected, double eps) {
        that(label, Math.abs(actual - expected) <= eps,
                "expected=" + expected + " actual=" + actual + " eps=" + eps);
    }

    public static void lt(String label, double actual, double bound) {
        that(label, actual < bound, "expected < " + bound + " actual=" + actual);
    }

    public static void atMost(String label, double actual, double bound) {
        that(label, actual <= bound, "expected <= " + bound + " actual=" + actual);
    }

    public static void atLeast(String label, double actual, double bound) {
        that(label, actual >= bound, "expected >= " + bound + " actual=" + actual);
    }
}
