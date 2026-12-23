package com.skydive.android.agent

class AndroidActionExecutor : ActionExecutor {
    override fun execute(action: AgentAction): Result<Unit> {
        val service = SkyDiveAccessibilityService.instance
            ?: return Result.failure(IllegalStateException("AccessibilityService is not enabled."))

        return runCatching {
            when (action.type) {
                AgentActionType.TAP_ELEMENT ->
                    check(service.findAndClick(action.targetId, action.targetText, null, null)) {
                        "Could not tap semantic target."
                    }

                AgentActionType.TAP_TEXT ->
                    check(service.findAndClick(null, action.targetText, null, null)) {
                        "Could not tap text target."
                    }

                AgentActionType.TAP_COORDINATE ->
                    check(service.tap(action.x ?: error("Missing x"), action.y ?: error("Missing y"))) {
                        "Coordinate tap was rejected."
                    }

                AgentActionType.TYPE_TEXT ->
                    check(service.typeText(action.text ?: error("Missing text"))) {
                        "No editable field accepted text."
                    }

                AgentActionType.SWIPE ->
                    check(
                        service.swipe(
                            action.x1 ?: error("Missing x1"),
                            action.y1 ?: error("Missing y1"),
                            action.x2 ?: error("Missing x2"),
                            action.y2 ?: error("Missing y2"),
                            action.durationMs
                        )
                    ) { "Swipe was rejected." }

                AgentActionType.SCROLL -> {
                    val x = action.x ?: 0
                    val y = action.y ?: 0
                    check(service.swipe(x, y, x, (y - 700).coerceAtLeast(0), action.durationMs)) {
                        "Scroll was rejected."
                    }
                }

                AgentActionType.BACK ->
                    check(service.pressBack()) { "Back action was rejected." }

                AgentActionType.WAIT ->
                    Thread.sleep(action.durationMs.coerceIn(100L, 5000L))

                AgentActionType.LAUNCH_APP ->
                    check(service.launchPackage(action.packageName ?: error("Missing packageName"))) {
                        "Could not launch requested package."
                    }

                AgentActionType.DONE,
                AgentActionType.ASK_USER,
                AgentActionType.STOP -> Unit
            }
        }
    }
}
