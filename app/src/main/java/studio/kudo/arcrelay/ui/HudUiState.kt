package studio.kudo.arcrelay.ui

import studio.kudo.arcrelay.domain.model.Phase

internal data class HudUiState(
    val phase: Phase = Phase.IDLE, val wave: Int = 1, val count: Int = 3,
    val score: Int = 0, val combo: Int = 0, val seconds: Int = 90,
    val instruction: String = "将手抬至视野内", val power: Int = 0,
    val record: Int = 0, val ready: Boolean = false, val menuLocked: Boolean = false
)

internal sealed interface HudEvent {
    data class Frame(val state: HudUiState) : HudEvent
    data class Record(val score: Int) : HudEvent
}
