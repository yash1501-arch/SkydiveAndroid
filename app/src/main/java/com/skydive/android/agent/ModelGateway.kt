package com.skydive.android.agent

data class ModelCapabilities(
    val vision: Boolean,
    val toolCalling: Boolean,
    val structuredOutput: Boolean,
    val streaming: Boolean = false,
    val audioInput: Boolean = false
)

data class ModelDecision(
    val action: AgentAction,
    val provider: String,
    val model: String,
    val finishReason: String? = null
)

interface ModelGateway {
    val model: String
    val capabilities: ModelCapabilities

    fun decide(goal: String, observation: Observation): ModelDecision
}
