package model;

/** 轴对齐包围盒。model 层自备，避免为了一个矩形依赖 java.awt.geom。 */
public final class Rect {

    public final double x, y, w, h;

    public Rect(double x, double y, double w, double h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    /** 以中心点 + 尺寸构造。 */
    public static Rect centered(double cx, double cy, double w, double h) {
        return new Rect(cx - w / 2, cy - h / 2, w, h);
    }

    public boolean intersects(Rect o) {
        return x < o.x + o.w && x + w > o.x && y < o.y + o.h && y + h > o.y;
    }

    public double left()   { return x; }
    public double right()  { return x + w; }
    public double top()    { return y; }
    public double bottom() { return y + h; }
    public double cx()     { return x + w / 2; }
    public double cy()     { return y + h / 2; }
}
