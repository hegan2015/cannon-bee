package model;

/**
 * 编队中的一个固定槽位。
 *
 * <p>这是本项目最关键的抽象（架构文档 §4.1）：编队不是「一堆自由实体」，
 * 而是「46 个固定位置 + 占用它的敌人」。这样俯冲回归知道回哪儿、
 * 清场判定只需看槽位是否全空、编队显示天然对齐。
 */
public final class Slot {

    public final int index;
    public final EnemyType type;
    /** 槽位中心坐标（预计算，不再变）。 */
    public final double x;
    public final double y;
    /** 占用者；null 表示这一格已被清空。 */
    public Enemy occupant;

    public Slot(int index, EnemyType type, double x, double y) {
        this.index = index;
        this.type = type;
        this.x = x;
        this.y = y;
    }

    public boolean isEmpty() {
        return occupant == null || !occupant.isAlive();
    }
}
