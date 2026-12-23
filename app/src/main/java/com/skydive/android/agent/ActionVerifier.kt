package com.skydive.android.agent

data class VerificationResult(
    val success: Boolean,
    val reason: String
)

class ActionVerifier {
    fun verify(action: AgentAction, before: Observation, after: Observation): VerificationResult {
        if (action.type == AgentActionType.WAIT) {
            return VerificationResult(true, "Wait completed.")
        }
        if (action.type == AgentActionType.ASK_USER ||
            action.type == AgentActionType.DONE ||
            action.type == AgentActionType.STOP
        ) {
            return VerificationResult(true, "Control-flow action does not require UI mutation verification.")
        }

        val semanticChanged =
            before.accessibilityVersion != after.accessibilityVersion ||
            before.packageName != after.packageName ||
            before.accessibilityElements.size != after.accessibilityElements.size

        val visualChanged =
            ObservationFingerprint.of(before) != ObservationFingerprint.of(after)

        val targetGone = when {
            !action.targetId.isNullOrBlank() ->
                after.accessibilityElements.none { it.id == action.targetId }
            !action.targetText.isNullOrBlank() ->
                after.accessibilityElements.none {
                    it.text?.contains(action.targetText, true) == true ||
                        it.contentDescription?.contains(action.targetText, true) == true
                }
            else -> false
        }

        val success = semanticChanged || visualChanged || targetGone
        return VerificationResult(
            success,
            if (success) "Post-action observation changed as expected." else "No observable UI change after action."
        )
    }
}
