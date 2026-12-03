package model;

/**
 * 供 UI 播放音效的事件。model 不认识 audio，只登记事件，由 UI 每帧 drain。
 *
 * <p>好处：音效设备不可用时内核照常运行，事件序列本身还能被自测断言。
 */
public enum GameEvent {
    PLAYER_FIRE,
    /**
     * 一局开始：开场旋律。
     *
     * <p>原版在进入战斗前会奏一段约 1.2 秒的旋律（COMPLEX_SOUNDS 序列 $1E68），
     * 是本作唯一一段有音高走向的曲子，也是"新的一局开始"的唯一听觉信号。
     */
    GAME_START,
    PLAYER_DIE,
    ENEMY_HIT,
    /** 有普通敌人脱队俯冲（每帧最多登记一次，残局全员出击也不叠音）。 */
    ENEMY_DIVE,
    /** 旗舰脱队俯冲：声音要比普通蜂更重（旗舰是最高价值威胁）。 */
    FLAGSHIP_DIVE,
    FLAGSHIP_HIT,
    BONUS_LIFE,
    /**
     * 背景低音节拍。
     *
     * <p>原版 Galaxian 没有旋律性 BGM，但有一记不断重复的低音"呼吸"，
     * 并随波次推进逐渐加快——它是紧张感的来源，也是"这一局还在进行中"的听觉锚点。
     *
     * <p>由内核按节奏登记（而非 UI 自己起定时器），这样节奏快慢受波次控制，
     * 且能在无头环境断言"波次越高，节拍间隔越短"。
     */
    BASS_PULSE
}
