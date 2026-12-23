package com.skydive.android.agent

enum class RiskLevel { LOW, MEDIUM, HIGH, CRITICAL }

data class SafetyDecision(
    val allowed: Boolean,
    val requiresConfirmation: Boolean,
    val risk: RiskLevel,
    val reason: String
)

class SafetyGate {
    fun evaluate(action: AgentAction, userGoal: String): SafetyDecision {
        val risk = when (action.type) {
            AgentActionType.TAP_ELEMENT,
            AgentActionType.TAP_TEXT,
            AgentActionType.TAP_COORDINATE,
            AgentActionType.SWIPE,
            AgentActionType.SCROLL,
            AgentActionType.BACK,
            AgentActionType.WAIT,
            AgentActionType.LAUNCH_APP,
            AgentActionType.STOP -> RiskLevel.LOW

            AgentActionType.TYPE_TEXT -> RiskLevel.MEDIUM

            AgentActionType.ASK_USER,
            AgentActionType.DONE -> RiskLevel.LOW
        }

        val lower = action.targetText.orEmpty().lowercase() + " " +
            action.text.orEmpty().lowercase() + " " +
            action.message.orEmpty().lowercase()

        val destructive = listOf(
            "delete", "remove", "purchase", "buy", "pay", "send",
            "submit", "confirm order", "transfer", "withdraw"
        ).any { lower.contains(it) }

        if (destructive && action.type != AgentActionType.ASK_USER) {
            return SafetyDecision(
                allowed = false,
                requiresConfirmation = false,
                risk = RiskLevel.CRITICAL,
                reason = "Potentially consequential action detected; model cannot approve its own action."
            )
        }

        return when (risk) {
            RiskLevel.LOW -> SafetyDecision(true, false, risk, "Low-risk navigation action.")
            RiskLevel.MEDIUM -> SafetyDecision(true, false, risk, "Ordinary text entry is allowed in prototype mode.")
            RiskLevel.HIGH -> SafetyDecision(false, true, risk, "Explicit confirmation required.")
            RiskLevel.CRITICAL -> SafetyDecision(false, false, risk, "Blocked by default.")
        }
    }
}
