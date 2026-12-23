package com.skydive.android.agent

enum class RecoveryType { RETRY, REOBSERVE, BACKTRACK, FAIL }

data class RecoveryDecision(
    val type: RecoveryType,
    val reason: String
)

class RecoveryEngine(private val maxRetries: Int = 2) {
    fun decide(action: AgentAction, retryCount: Int, before: Observation, after: Observation): RecoveryDecision {
        if (retryCount >= maxRetries) {
            return RecoveryDecision(RecoveryType.FAIL, "Retry budget exhausted.")
        }

        if (before.packageName != after.packageName) {
            return RecoveryDecision(RecoveryType.REOBSERVE, "App/package changed; re-ground the next action.")
        }

        return when (action.type) {
            AgentActionType.TAP_ELEMENT,
            AgentActionType.TAP_TEXT,
            AgentActionType.TAP_COORDINATE,
            AgentActionType.TYPE_TEXT -> RecoveryDecision(
                RecoveryType.REOBSERVE,
                "Target may be stale; re-ground before retrying."
            )

            AgentActionType.SWIPE,
            AgentActionType.SCROLL,
            AgentActionType.BACK -> RecoveryDecision(
                RecoveryType.RETRY,
                "Navigation action produced no observable change."
            )

            else -> RecoveryDecision(RecoveryType.REOBSERVE, "Re-observe current state.")
        }
    }
}
