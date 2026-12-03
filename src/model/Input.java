package model;

/**
 * 一帧的输入快照。
 *
 * <p>UI 只负责把按键翻译成这个值对象，逻辑如何消费由 {@link World} 决定。
 * 这样「输入对世界的影响」可以被自测精确断言，也堵死了 UI 直改实体的后门。
 */
public final class Input {

    public final boolean left;
    public final boolean right;
    public final boolean fire;

    public Input(boolean left, boolean right, boolean fire) {
        this.left = left;
        this.right = right;
        this.fire = fire;
    }

    public static Input none() {
        return new Input(false, false, false);
    }

    public static Input of(boolean left, boolean right, boolean fire) {
        return new Input(left, right, fire);
    }
}
