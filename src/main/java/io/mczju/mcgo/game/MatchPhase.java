package io.mczju.mcgo.game;

/** 一局内部的阶段；与 MGC 的 WAITING/STATING/RUNNING 分开，避免把倒计时塞进 MGC 状态机。 */
public enum MatchPhase {
    WAITING,
    COUNTDOWN,
    PREP,
    /** 加时局前的 15s 准备；与 PREP 一样允许购买，但经济不重置。 */
    OVERTIME_PREP,
    LIVE,
    ROUND_END,
    HALF_SWAP,
    ENDED
}
