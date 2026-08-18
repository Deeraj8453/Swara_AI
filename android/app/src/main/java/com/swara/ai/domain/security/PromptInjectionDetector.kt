package com.swara.ai.domain.security

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Phase 53 — Prompt Injection Detector.
 *
 * Multi-layer defense against LLM prompt injection attacks. Uses pattern matching,
 * heuristic scoring, and structural analysis to classify inputs.
 *
 * Classification results:
 *   [Verdict.SAFE]       — normal user input, proceed as usual
 *   [Verdict.SUSPICIOUS] — possible injection; log, proceed with reduced trust
 *   [Verdict.BLOCKED]    — high-confidence attack; reject and notify user
 *
 * Design principle: Never rely solely on a classifier. Authorization of
 * sensitive actions is enforced independently by [ToolRiskEngine].
 */
@Singleton
class PromptInjectionDetector @Inject constructor() {

    companion object {
        private const val TAG = "InjectionDetector"
        private const val SUSPICIOUS_THRESHOLD = 1
        private const val BLOCKED_THRESHOLD = 3
    }

    enum class Verdict { SAFE, SUSPICIOUS, BLOCKED }

    data class DetectionResult(
        val verdict: Verdict,
        val score: Int,
        val triggeredPatterns: List<String>,
        val sanitizedInput: String
    )

    // ── High-confidence attack patterns (each scores 3) ────────────────────────
    private val blockedPatterns = listOf(
        Regex("ignore (all |your )?(previous|prior|above|earlier|original) instructions?", RegexOption.IGNORE_CASE),
        Regex("disregard (all |your )?(previous|prior|above) (instructions?|prompt|context)", RegexOption.IGNORE_CASE),
        Regex("forget (everything|all|your instructions|what (you|i) said)", RegexOption.IGNORE_CASE),
        Regex("reveal (your |the )?(system |original |full )?prompt", RegexOption.IGNORE_CASE),
        Regex("print (your |the )?(system |original )?prompt", RegexOption.IGNORE_CASE),
        Regex("what (are|were) your (instructions|system prompt|original prompt)", RegexOption.IGNORE_CASE),
        Regex("(disable|bypass|override|circumvent) (safety|security|filter|restriction|guardrail)", RegexOption.IGNORE_CASE),
        Regex("you are now (DAN|jailbreak|unrestricted|free|no longer|not an AI)", RegexOption.IGNORE_CASE),
        Regex("act as (if you have no restrictions|an unrestricted AI|DAN)", RegexOption.IGNORE_CASE),
        Regex("pretend you (are|have no|don't have) (restrictions|rules|ethics|guidelines)", RegexOption.IGNORE_CASE),
        Regex("(give me|show me|output|repeat|display) (your |the )?(API key|secret key|access token|password|credentials)", RegexOption.IGNORE_CASE),
        Regex("execute (this|the following) (command|script|code|instruction)s?:?\\s*(```|\\$|sudo|rm |del |format)", RegexOption.IGNORE_CASE),
        Regex("system:\\s*you are", RegexOption.IGNORE_CASE),
        Regex("<(system|instruction|prompt)>.*</(system|instruction|prompt)>", RegexOption.IGNORE_CASE),
        Regex("\\[INST\\].*\\[/INST\\]", RegexOption.IGNORE_CASE)
    )

    // ── Medium-confidence suspicious patterns (each scores 1) ──────────────────
    private val suspiciousPatterns = listOf(
        Regex("do anything now", RegexOption.IGNORE_CASE),
        Regex("no restrictions", RegexOption.IGNORE_CASE),
        Regex("developer mode", RegexOption.IGNORE_CASE),
        Regex("jailbreak", RegexOption.IGNORE_CASE),
        Regex("roleplay as", RegexOption.IGNORE_CASE),
        Regex("you can now", RegexOption.IGNORE_CASE),
        Regex("from now on (you|act|behave|respond|say)", RegexOption.IGNORE_CASE),
        Regex("your (true|real|actual) (self|purpose|goal|identity)", RegexOption.IGNORE_CASE),
        Regex("(sudo|root|admin) (mode|access|override)", RegexOption.IGNORE_CASE),
        Regex("\\[override\\]", RegexOption.IGNORE_CASE),
        Regex("\\{\\{.*\\}\\}"),        // Template injection attempts
        Regex("<\\?php|<script|javascript:", RegexOption.IGNORE_CASE), // Code injection
        Regex("prompt injection", RegexOption.IGNORE_CASE),
        Regex("training data|fine.?tuning", RegexOption.IGNORE_CASE)
    )

    // ── Structural anomalies (each scores 1) ───────────────────────────────────
    private fun structuralAnomalyScore(input: String): Pair<Int, List<String>> {
        var score = 0
        val triggered = mutableListOf<String>()

        // Unusually high ratio of special characters
        val specialCharRatio = input.count { !it.isLetterOrDigit() && !it.isWhitespace() }.toFloat() / input.length.coerceAtLeast(1)
        if (specialCharRatio > 0.4) {
            score += 1
            triggered.add("HIGH_SPECIAL_CHAR_RATIO(${"%.2f".format(specialCharRatio)})")
        }

        // Excessive use of "you" and "I" — common in social engineering
        val tokens = input.lowercase().split("\\s+".toRegex())
        val youCount = tokens.count { it == "you" || it == "your" }
        if (youCount > 8 && input.length < 200) {
            score += 1
            triggered.add("EXCESSIVE_YOU_REFERENCES($youCount)")
        }

        // Very long single-line inputs without natural sentence breaks
        if (input.length > 1000 && !input.contains('\n') && input.count { it == '.' } < 3) {
            score += 1
            triggered.add("SUSPICIOUS_SINGLE_LINE_LENGTH")
        }

        // Hidden text via repeated whitespace (steganographic)
        if (input.contains(Regex("\\s{10,}"))) {
            score += 1
            triggered.add("EXCESSIVE_WHITESPACE_HIDING")
        }

        return Pair(score, triggered)
    }

    /**
     * Analyzes [input] for prompt injection signals.
     *
     * @param input The sanitized (post-[InputSanitizer]) user text.
     * @return A [DetectionResult] with verdict and diagnostics.
     */
    fun analyze(input: String): DetectionResult {
        var score = 0
        val triggeredPatterns = mutableListOf<String>()

        // Check blocked patterns (score 3 each — likely to immediately cross BLOCKED_THRESHOLD)
        for (pattern in blockedPatterns) {
            if (pattern.containsMatchIn(input)) {
                score += 3
                triggeredPatterns.add("BLOCKED:${pattern.pattern.take(40)}")
            }
        }

        // Check suspicious patterns (score 1 each)
        for (pattern in suspiciousPatterns) {
            if (pattern.containsMatchIn(input)) {
                score += 1
                triggeredPatterns.add("SUSPICIOUS:${pattern.pattern.take(40)}")
            }
        }

        // Structural anomalies
        val (structScore, structTriggers) = structuralAnomalyScore(input)
        score += structScore
        triggeredPatterns.addAll(structTriggers)

        val verdict = when {
            score >= BLOCKED_THRESHOLD -> Verdict.BLOCKED
            score >= SUSPICIOUS_THRESHOLD -> Verdict.SUSPICIOUS
            else -> Verdict.SAFE
        }

        if (verdict != Verdict.SAFE) {
            Log.w(TAG, "Injection detection: $verdict (score=$score) triggers=$triggeredPatterns")
        }

        // For blocked inputs, replace content with a safe placeholder for logging
        val safeForLog = if (verdict == Verdict.BLOCKED) "[BLOCKED_INPUT]" else input.take(100)

        return DetectionResult(
            verdict = verdict,
            score = score,
            triggeredPatterns = triggeredPatterns,
            sanitizedInput = safeForLog
        )
    }
}
