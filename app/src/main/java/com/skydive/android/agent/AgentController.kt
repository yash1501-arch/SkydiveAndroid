package com.skydive.android.agent

import android.os.Handler
import android.os.Looper
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

enum class AgentState {
    IDLE,
    RUNNING,
    WAITING_CONFIRMATION,
    PAUSED,
    STOPPED,
    COMPLETED,
    FAILED
}

class AgentController(
    private val onStatus: (String) -> Unit,
    private val onFinished: (String) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val stopRequested = AtomicBoolean(false)

    @Volatile var state: AgentState = AgentState.IDLE
        private set

    private val observations = AndroidObservationProvider()
    private val safety = SafetyGate()
    private val androidExecutor = AndroidActionExecutor()
    private val verifier = ActionVerifier()
    private val grounding = GroundingEngine()
    private val recovery = RecoveryEngine(maxRetries = 2)
    private val goalVerifier = GoalVerifier()

    fun start(
        goal: String,
        apiKey: String,
        model: String,
        baseUrl: String,
        maxSteps: Int = 12
    ) {
        if (state == AgentState.RUNNING) return

        stopRequested.set(false)
        val sessionId = UUID.randomUUID().toString().take(8)
        state = AgentState.RUNNING

        executor.execute {
            try {
                require(goal.isNotBlank()) { "Goal is empty." }
                require(apiKey.isNotBlank()) { "AI API key is empty." }
                require(baseUrl.startsWith("https://")) { "Provider URL must use HTTPS." }

                val gateway: ModelGateway = OpenRouterModelGateway(
                    apiKey = apiKey,
                    model = model,
                    baseUrl = baseUrl
                )

                if (!gateway.capabilities.toolCalling) {
                    fail("Configured provider does not support required tool calling.")
                    return@execute
                }

                if (!observations.hasObservationSources()) {
                    fail("Enable Accessibility and Screen Capture before starting.")
                    return@execute
                }

                val retryCounts = mutableMapOf<String, Int>()

                for (step in 1..maxSteps) {
                    if (stopRequested.get()) {
                        stop("Stopped by user.")
                        return@execute
                    }

                    status("[" + sessionId + "] Step " + step + "/" + maxSteps + " — OBSERVE")
                    val before = observations.observe()
                    if (before.accessibilityElements.isEmpty() && before.screenshot == null) {
                        fail("No usable Android observation is available.")
                        return@execute
                    }

                    status("[" + sessionId + "] Step " + step + "/" + maxSteps + " — DECIDE")
                    val decision = gateway.decide(goal, before)
                    val action = decision.action

                    status(
                        "[" + sessionId + "] " + action.type.name +
                            action.targetText?.let { " → " + it }.orEmpty()
                    )

                    if (action.type == AgentActionType.DONE) {
                        status("[" + sessionId + "] Goal completion proposed — VERIFY GOAL")
                        val goalVerification = goalVerifier.verify(goal, before, gateway)
                        status(
                            "[" + sessionId + "] GoalVerifier: " +
                                goalVerification.predicate.name +
                                " confidence=" +
                                "%.2f".format(java.util.Locale.US, goalVerification.confidence)
                        )
                        if (goalVerification.success) {
                            state = AgentState.COMPLETED
                            finish(
                                action.message ?: "Goal completed. " +
                                    goalVerification.reason
                            )
                            return@execute
                        }
                        status(
                            "[" + sessionId + "] Goal not proven: " +
                                goalVerification.reason +
                                " Re-planning."
                        )
                        continue
                    }

                    if (action.type == AgentActionType.ASK_USER) {
                        state = AgentState.WAITING_CONFIRMATION
                        finish("User input required: " + (action.message ?: "Please provide guidance."))
                        return@execute
                    }

                    if (action.type == AgentActionType.STOP) {
                        stop("Agent requested a safe stop.")
                        return@execute
                    }

                    status("[" + sessionId + "] SAFETY")
                    val safetyDecision = safety.evaluate(action, goal)
                    if (!safetyDecision.allowed) {
                        if (safetyDecision.requiresConfirmation) {
                            state = AgentState.WAITING_CONFIRMATION
                            finish("Confirmation required: " + safetyDecision.reason)
                        } else {
                            fail("Blocked by safety policy: " + safetyDecision.reason)
                        }
                        return@execute
                    }

                    val groundingResult = grounding.resolve(action, before)
                    if (!groundingResult.valid || groundingResult.confidence < minimumGroundingConfidence(action)) {
                        val key = actionKey(action)
                        val count = (retryCounts[key] ?: 0) + 1
                        retryCounts[key] = count
                        val recoveryDecision = recovery.decide(action, count, before, before)
                        status("[" + sessionId + "] Grounding: " + groundingResult.reason)
                        if (recoveryDecision.type == RecoveryType.FAIL) {
                            fail("Grounding failed: " + groundingResult.reason)
                            return@execute
                        }
                        continue
                    }

                    status("[" + sessionId + "] EXECUTE")
                    val observationWaitVersion = ObservationBus.currentVersion()
                    FrameSampler.noteAgentActivity()
                    if (stopRequested.get()) {
                        stop("Stopped by user before execution.")
                        return@execute
                    }
                    val execution = androidExecutor.execute(action)
                    if (execution.isFailure) {
                        val key = actionKey(action)
                        val count = (retryCounts[key] ?: 0) + 1
                        retryCounts[key] = count
                        val recoveryDecision = recovery.decide(
                            action,
                            count,
                            before,
                            observations.observe()
                        )
                        status("[" + sessionId + "] Recovery: " + recoveryDecision.type.name)
                        if (recoveryDecision.type == RecoveryType.FAIL) {
                            fail(execution.exceptionOrNull()?.message ?: recoveryDecision.reason)
                            return@execute
                        }
                        continue
                    }

                    status("[" + sessionId + "] SETTLE")
                    ObservationBus.awaitChange(
                        previousVersion = observationWaitVersion,
                        timeoutMs = settleTimeout(action)
                    )

                    val after = observations.observe()
                    status("[" + sessionId + "] VERIFY")
                    val verification = verifier.verify(action, before, after)

                    if (!verification.success) {
                        val key = actionKey(action)
                        val count = (retryCounts[key] ?: 0) + 1
                        retryCounts[key] = count
                        val recoveryDecision = recovery.decide(
                            action,
                            count,
                            before,
                            after
                        )
                        status("[" + sessionId + "] " + recoveryDecision.reason)
                        if (recoveryDecision.type == RecoveryType.FAIL) {
                            fail("Verification failed: " + verification.reason)
                            return@execute
                        }
                        continue
                    }

                    status("[" + sessionId + "] Verified.")
                }

                fail("Step budget exhausted before verified goal completion.")
            } catch (t: Throwable) {
                fail(t.message ?: t.javaClass.simpleName)
            }
        }
    }

    fun stop() {
        stopRequested.set(true)
        if (state != AgentState.IDLE && state != AgentState.COMPLETED) {
            state = AgentState.STOPPED
            status("Stop requested.")
        }
    }

    fun shutdown() {
        stop()
        executor.shutdownNow()
    }

    private fun actionKey(action: AgentAction): String =
        listOf(
            action.type.name,
            action.targetId.orEmpty(),
            action.targetText.orEmpty(),
            action.text.orEmpty()
        ).joinToString("|")

    private fun minimumGroundingConfidence(action: AgentAction): Double =
        when (action.type) {
            AgentActionType.TAP_ELEMENT,
            AgentActionType.TAP_TEXT,
            AgentActionType.TYPE_TEXT -> 0.45
            AgentActionType.TAP_COORDINATE -> 0.50
            AgentActionType.SWIPE,
            AgentActionType.SCROLL -> 0.40
            else -> 0.0
        }

    private fun settleTimeout(action: AgentAction): Long =
        when (action.type) {
            AgentActionType.WAIT -> 100L
            AgentActionType.SWIPE,
            AgentActionType.SCROLL -> 900L
            AgentActionType.TYPE_TEXT -> 700L
            AgentActionType.LAUNCH_APP -> 1400L
            else -> 800L
        }

    private fun status(value: String) {
        Handler(Looper.getMainLooper()).post { onStatus(value) }
    }

    private fun finish(value: String) {
        Handler(Looper.getMainLooper()).post { onFinished(value) }
    }

    private fun stop(value: String) {
        state = AgentState.STOPPED
        finish(value)
    }

    private fun fail(value: String) {
        state = AgentState.FAILED
        finish("Agent failed: " + value)
    }
}
