package com.skydive.android.agent

data class GroundingResult(
    val valid: Boolean,
    val confidence: Double,
    val element: GroundedElement? = null,
    val reason: String
)

class GroundingEngine {
    fun resolve(action: AgentAction, observation: Observation): GroundingResult {
        return when (action.type) {
            AgentActionType.TAP_ELEMENT -> resolveById(action.targetId, observation)
            AgentActionType.TAP_TEXT -> resolveByText(action.targetText, observation)
            AgentActionType.TYPE_TEXT -> {
                val target = observation.groundedElements.firstOrNull {
                    it.element.editable && it.element.enabled
                }
                if (target != null) {
                    GroundingResult(true, target.groundingConfidence, target, "Editable target grounded.")
                } else {
                    GroundingResult(false, 0.0, reason = "No enabled editable field is grounded.")
                }
            }

            AgentActionType.TAP_COORDINATE -> {
                val valid = action.x != null && action.y != null &&
                    action.x >= 0 && action.y >= 0 &&
                    (observation.displayWidth <= 0 || action.x < observation.displayWidth) &&
                    (observation.displayHeight <= 0 || action.y < observation.displayHeight)
                GroundingResult(
                    valid = valid,
                    confidence = if (valid) 0.55 else 0.0,
                    reason = if (valid) "Coordinate is inside the observed display." else "Coordinate is outside the observed display."
                )
            }

            AgentActionType.SWIPE -> {
                val valid = listOf(action.x1, action.y1, action.x2, action.y2).all { it != null }
                GroundingResult(valid, if (valid) 0.5 else 0.0, reason = "Swipe coordinates validated.")
            }

            AgentActionType.SCROLL,
            AgentActionType.BACK,
            AgentActionType.WAIT,
            AgentActionType.LAUNCH_APP,
            AgentActionType.DONE,
            AgentActionType.ASK_USER,
            AgentActionType.STOP -> GroundingResult(true, 1.0, reason = "Action does not require a UI target.")
        }
    }

    private fun resolveById(id: String?, observation: Observation): GroundingResult {
        if (id.isNullOrBlank()) {
            return GroundingResult(false, 0.0, reason = "tap_element requires targetId.")
        }

        val target = observation.groundedElements.firstOrNull { it.element.id == id }
        return if (target != null) {
            GroundingResult(true, target.groundingConfidence, target, "Semantic target id is present.")
        } else {
            GroundingResult(false, 0.0, reason = "Semantic target id is stale or missing.")
        }
    }

    private fun resolveByText(text: String?, observation: Observation): GroundingResult {
        if (text.isNullOrBlank()) {
            return GroundingResult(false, 0.0, reason = "tap_text requires targetText.")
        }

        val exact = observation.groundedElements.firstOrNull {
            it.element.text.equals(text, ignoreCase = true) ||
                it.element.contentDescription.equals(text, ignoreCase = true)
        }
        val partial = observation.groundedElements.firstOrNull {
            it.element.text?.contains(text, ignoreCase = true) == true ||
                it.element.contentDescription?.contains(text, ignoreCase = true) == true
        }
        val target = exact ?: partial

        return if (target != null) {
            val confidence = if (exact != null) {
                target.groundingConfidence
            } else {
                (target.groundingConfidence - 0.10).coerceAtLeast(0.0)
            }
            GroundingResult(true, confidence, target, "Text target is grounded.")
        } else {
            GroundingResult(false, 0.0, reason = "Text target is not present in the current observation.")
        }
    }
}
