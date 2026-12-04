package model;

/**
 * 一只蜜蜂（含旗舰）。
 *
 * <p>状态机见 {@link EnemyState}。所有位置更新都走 {@link #update}，
 * UI 永远不直接写坐标。
 */
public final class Enemy {

    public final EnemyType type;
    /** 归属槽位下标；回归时飞回这里。 */
    public final int slotIndex;

    public double x;
    public double y;

    public EnemyState state = EnemyState.FORMATION;

    /** 俯冲已持续时间。 */
    public double diveTimer;
    /** 离队弧已走到的表项下标（0..ARC_DX.length）。 */
    public int arcFrame;
    /** 俯冲曲线相位，每只不同，避免整队排出同一条轨迹。 */
    public final double divePhase;
    /** 下一次可开火倒计时（仅 DIVING 有意义）。 */
    public double fireTimer;

    /**
     * 这只蜜蜂「活着飞完过几次俯冲」（原版 {@code INFLIGHT_ALIEN.SortieCount @ix+$17}）。
     *
     * <p><b>为什么要记住</b>：原版 {@code $0FBE-$101C} 在 {@code SortieCount >= 4}
     * 之后会让蜜蜂每帧把 {@code PivotYValue} 朝玩家挪 1px——飞得越久的老油条越粘人。
     * 本作此前每次俯冲都从零开始，同一只蜜蜂打了十次还是同样的笨。这个计数器让它
     * 们「积累经验」，越到后期越难缠，也让玩家能感觉到「这只我熟」。
     *
     * <p>只在<b>正常离开屏幕后归队</b>时累加；被击落则随对象一起消失。
     */
    public int sortieCount;

    /**
     * 本次俯冲的开火瞄准点（横向），由内核在发射意图确立时算好。
     *
     * <p>原本开火只是「计时器到点 → 在自身 x 处生成子弹」，方向完全随机。
     * 现在改为先判定「是否已对准」，再按玩家位置（含提前量）生成子弹，
     * 子弹才会真的朝玩家那条竖线飞。见 {@link Tuning#AIM_TOLERANCE_BASE}。
     */
    public double aimX;
    /** 本次俯冲是否已经确立过瞄准点（避免每帧重算导致提前量抖动）。 */
    public boolean aimLocked;

    /** 仅旗舰：当前存活的护卫数。 */
    public int escorts;
    /**
     * 仅旗舰：起飞时的护卫数。
     *
     * <p>用来区分「起飞就单飞（150）」与「起飞带 2 个但都被打掉（800）」——
     * 两者事后 {@code escorts} 都是 0，只看它就分不出来（需求 C10）。
     *
     * <p>不能是 final：它由 {@link DiveScheduler#startDive} 在<b>起飞那一刻</b>写入，
     * 而 Enemy 在编队里构建时就知道「这一波它还没起飞」。
     */
    public int escortsAtDive;

    /**
     * 仅护卫红蜂：它护的是哪只旗舰。
     *
     * <p>没有这个反向引用就无法区分「被击落的红蜂正在护航」与「红蜂自己单飞」，
     * 前者该给旗舰扣护卫数（→800），后者不该。
     */
    public Enemy escortOwner;

    /**
     * 护航时相对旗舰的横向偏移（起飞那一刻锁定）。
     *
     * <p>原版里护卫"全程紧贴旗舰"，是整支三机小队一起压下来，视觉上很有压迫感。
     * 之前只是让它们<b>同时起飞</b>、之后各飞各的，很快就散成一团，
     * 压迫感和"护卫"的辨识度都没了。用这个偏移做硬锁定即可复刻。
     */
    public double escortOffset;

    /** 护航时相对旗舰的纵向偏移（同上，保证整队一起压下来）。 */
    public double escortOffsetY;


    /**
     * 翻跟头（loop the loop）进度：角位移累计，0 表示没在翻。
     *
     * <p>原版 {@code $0F79} 判定「屏幕中部上下都有余量」时会让蜜蜂做一次
     * 360° 回环（{@code $101F INFLIGHT_ALIEN_LOOP_THE_LOOP}），然后继续俯冲。
     * 本作没有单独的状态值，靠这个计数器在 DIVING 内临时接管运动。
     */
    public double loopAngle;
    /** 翻跟头圆心与半径，起翻那一刻锁定，否则会边翻边漂。 */
    public double loopCx, loopCy, loopR;
    /** 翻跟头方向：+1 顺时针（向右翻），-1 逆时针。 */
    public double loopDir;
    /** 本段俯冲是否已经翻过——每段只翻一次，避免来回转圈。 */
    public boolean loopDone;

    /**
     * 本段俯冲是否抽中了「要翻跟头」——起飞时抽一次签就定下来。
     *
     * <p>抽签放在起飞时刻（{@link DiveScheduler#startDive}），而不是每帧再判一次。
     * 每帧判会把「概率」累积成「必然」：带内要待十几帧，30%/帧 等价于 100%
     * （实测 150/150）。放在起飞这里，概率才等于真实比例。
     */
    public boolean loopPlanned;

    /** 编队中轻微浮动的相位。 */
    public final double wigglePhase;

    /**
     * 上一帧的实际水平速度（逻辑像素/秒），仅俯冲时有意义，其余状态为 0。
     *
     * <p><b>为什么内核要记录一个"给渲染用"的值</b>：俯冲的横向运动是
     * 「正弦摆动 + 朝玩家收拢」两个力叠加的结果，渲染层拿不到中间的 sway 项，
     * 无法自己反推出真正的朝向。与其让 UI 猜，不如内核在算位移的那一行
     * 顺手记下真实速度——UI 只负责把「速度方向」翻译成「身体倾斜」。
     */
    public double vx;

    /**
     * 这只蜜蜂的<b>摆动风格</b>（0.15 ~ 1.4，随机）。
     *
     * <p><b>为什么需要每只不同</b>：俯冲的水平摆动原本只有 {@code divePhase} 随机，
     * 它只决定「从哪个方向开始摆」，幅度对全队一样。结果是整队俯冲轨迹是同一族
     * 曲线的相位平移，看着整齐划一、缺少个体差异。
     *
     * <p>原版里有的蜜蜂几乎笔直扑过来（威胁感强、好躲），有的绕大弧线蛇形接近
     * （难预判）。这个系数让每只在「直」和「蛇形」之间随机分布。
     *
     * <p>下限不用 0，保留一点摆动，避免出现机械的绝对直线。
     */
    public final double swayScale;

    public Enemy(EnemyType type, int slotIndex, double x, double y,
                 double divePhase, double wigglePhase, double fireTimer,
                 double swayScale) {
        this.type = type;
        this.slotIndex = slotIndex;
        this.x = x;
        this.y = y;
        this.divePhase = divePhase;
        this.wigglePhase = wigglePhase;
        this.fireTimer = fireTimer;
        this.swayScale = swayScale;
    }

    /** 供 {@link Formation} 创建旗舰（护卫数在起飞时才确定，这里不传）。 */
    public static Enemy flagship(int slotIndex, double x, double y,
                                 double divePhase, double wigglePhase,
                                 double fireTimer, double swayScale) {
        return new Enemy(EnemyType.FLAGSHIP, slotIndex, x, y,
                divePhase, wigglePhase, fireTimer, swayScale);
    }

    public boolean isAlive() {
        return state != EnemyState.DEAD;
    }

    /**
     * 能否开火：<b>只有俯冲中的敌人才开火</b>（需求 C7）。
     * 全项目只有这一处定义，自测直接断言它。
     */
    public boolean canFire() {
        return state == EnemyState.DIVING;
    }

    public double w() { return type.w(); }
    public double h() { return type.h(); }

    public Rect box() {
        return Rect.centered(x, y, w(), h());
    }

    /** 命中判定用：稍微收窄，避免「擦边判中」的手感抱怨。 */
    public Rect hitBox() {
        return Rect.centered(x, y, w() * 0.85, h() * 0.85);
    }

    public boolean isDiving() {
        return state == EnemyState.DIVING;
    }
}
