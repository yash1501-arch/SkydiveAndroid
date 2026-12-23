package com.skydive.android.agent

interface ActionExecutor {
    fun execute(action: AgentAction): Result<Unit>
}
