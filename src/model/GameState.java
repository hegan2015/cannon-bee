package model;

/** 顶层状态机（需求 §3.8）。 */
public enum GameState {

    /** 标题画面，等待 Enter。 */
    TITLE,
    /** 正常游玩。 */
    PLAYING,
    /** 玩家死亡、等待复位。 */
    RESPAWNING,
    /** 暂停（逻辑时间不前进，需求 A15）。 */
    PAUSED,
    /** 一轮清空后的过场。 */
    WAVE_CLEAR,
    /** 命数耗尽。 */
    GAME_OVER
}
